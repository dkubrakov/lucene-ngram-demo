package com.example.lucenesearch.search;

import com.example.lucenesearch.api.Hit;
import com.example.lucenesearch.api.SearchResponse;
import com.example.lucenesearch.index.LuceneIndexService;
import com.example.lucenesearch.index.NGramQueryBuilder;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.Sort;
import org.apache.lucene.search.SortField;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.search.uhighlight.DefaultPassageFormatter;
import org.apache.lucene.search.uhighlight.UnifiedHighlighter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Поиск: сортировка по score (при равенстве — по id), отсечение по абсолютному
 * и относительному порогу, подсветка совпадений.
 */
@Service
public class SearchService {

    private static final Sort SORT_BY_SCORE_THEN_ID = new Sort(
            SortField.FIELD_SCORE,
            new SortField(LuceneIndexService.ID, SortField.Type.LONG));

    private final LuceneIndexService index;
    private final NGramQueryBuilder queryBuilder;
    private final Analyzer analyzer;
    private final int maxLimit;

    public SearchService(
            LuceneIndexService index,
            NGramQueryBuilder queryBuilder,
            Analyzer analyzer,
            @Value("${app.search.max-limit:100}") int maxLimit) {
        this.index = index;
        this.queryBuilder = queryBuilder;
        this.analyzer = analyzer;
        this.maxLimit = maxLimit;
    }

    public SearchResponse search(String text, int limit, float minScore, float minRelativeScore)
            throws IOException {

        long started = System.nanoTime();

        if (text == null || text.isBlank() || limit <= 0) {
            return empty(started);
        }

        int size = Math.min(limit, maxLimit);
        float absoluteThreshold = Math.max(0f, minScore);
        float relativeThreshold = Math.max(0f, Math.min(1f, minRelativeScore));

        Query query = queryBuilder.build(text);
        IndexSearcher searcher = index.acquireSearcher();

        try {
            // doDocScores = true: иначе при сортировке Lucene не заполняет score (будет NaN)
            TopDocs topDocs = searcher.search(query, size, SORT_BY_SCORE_THEN_ID, true);

            if (topDocs.scoreDocs.length == 0) {
                return empty(started);
            }

            float bestScore = topDocs.scoreDocs[0].score;

            UnifiedHighlighter highlighter = UnifiedHighlighter.builder(searcher, analyzer)
                    .withFormatter(new DefaultPassageFormatter(
                            "<mark>", "</mark>", " \u2026 ", true))
                    .withMaxLength(20_000)
                    .build();

            Map<String, String[]> snippets = highlighter.highlightFields(
                    new String[]{LuceneIndexService.DATA, LuceneIndexService.DESCRIPTION},
                    query,
                    topDocs,
                    new int[]{2, 2});

            StoredFields storedFields = searcher.storedFields();
            List<Hit> hits = new ArrayList<>();

            for (int i = 0; i < topDocs.scoreDocs.length; i++) {
                ScoreDoc scoreDoc = topDocs.scoreDocs[i];
                float relativeScore = bestScore > 0f
                        ? scoreDoc.score / bestScore
                        : 0f;

                if (scoreDoc.score < absoluteThreshold || relativeScore < relativeThreshold) {
                    continue;
                }

                Document document = storedFields.document(scoreDoc.doc);

                hits.add(new Hit(
                        document.getField(LuceneIndexService.ID).numericValue().longValue(),
                        scoreDoc.score,
                        relativeScore,
                        document.get(LuceneIndexService.DATA),
                        document.get(LuceneIndexService.DESCRIPTION),
                        snippet(snippets, LuceneIndexService.DATA, i),
                        snippet(snippets, LuceneIndexService.DESCRIPTION, i)));
            }

            return new SearchResponse(
                    hits,
                    topDocs.totalHits.value(),
                    bestScore,
                    elapsedMs(started));

        } finally {
            index.releaseSearcher(searcher);
        }
    }

    private static List<String> snippet(Map<String, String[]> snippets, String field, int index) {
        String[] values = snippets.get(field);
        if (values == null || index >= values.length || values[index] == null) {
            return List.of();
        }
        return List.of(values[index]);
    }

    private static SearchResponse empty(long started) {
        return new SearchResponse(List.of(), 0, 0f, elapsedMs(started));
    }

    private static long elapsedMs(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }
}
