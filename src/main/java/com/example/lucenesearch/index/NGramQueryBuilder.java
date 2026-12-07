package com.example.lucenesearch.index;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermQuery;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Строит BooleanQuery из n-грамм запроса: чем больше n-грамм совпало, тем выше score.
 *
 * <p>Порог {@code minShouldMatch} — доля n-грамм, которая обязана совпасть.
 * 0.3–0.4 ищет «нечётко», 0.5–0.7 — точнее.</p>
 */
@Component
public class NGramQueryBuilder {

    private static final int MAX_QUERY_CHARS = 512;
    private static final int MAX_GRAMS = 512;

    private final Analyzer analyzer;
    private final float minShouldMatchRatio;

    public NGramQueryBuilder(
            Analyzer analyzer,
            @Value("${app.search.min-should-match:0.4}") float minShouldMatchRatio) {
        this.analyzer = analyzer;
        this.minShouldMatchRatio = Math.max(0f, Math.min(1f, minShouldMatchRatio));
    }

    public Query build(String text) throws IOException {
        Set<String> grams = extractGrams(text);
        if (grams.isEmpty()) {
            return new MatchNoDocsQuery("empty or blank query");
        }

        int minShouldMatch = Math.max(1, (int) Math.ceil(grams.size() * minShouldMatchRatio));

        BooleanQuery.Builder root = new BooleanQuery.Builder();
        root.add(new BoostQuery(fieldQuery(LuceneIndexService.DATA, grams, minShouldMatch), 1.0f),
                BooleanClause.Occur.SHOULD);
        root.add(new BoostQuery(fieldQuery(LuceneIndexService.DESCRIPTION, grams, minShouldMatch), 1.5f),
                BooleanClause.Occur.SHOULD);

        return root.build();
    }

    private Set<String> extractGrams(String text) throws IOException {
        String limited = text.length() > MAX_QUERY_CHARS
                ? text.substring(0, MAX_QUERY_CHARS)
                : text;

        Set<String> grams = new LinkedHashSet<>();

        try (TokenStream tokens = analyzer.tokenStream(LuceneIndexService.DATA, limited)) {
            CharTermAttribute term = tokens.addAttribute(CharTermAttribute.class);
            tokens.reset();

            while (tokens.incrementToken()) {
                grams.add(term.toString());
                if (grams.size() >= MAX_GRAMS) {
                    break;
                }
            }

            tokens.end();
        }

        return grams;
    }

    private static Query fieldQuery(String field, Set<String> grams, int minShouldMatch) {
        BooleanQuery.Builder builder = new BooleanQuery.Builder();

        for (String gram : grams) {
            builder.add(new TermQuery(new Term(field, gram)), BooleanClause.Occur.SHOULD);
        }

        builder.setMinimumNumberShouldMatch(minShouldMatch);
        return builder.build();
    }
}
