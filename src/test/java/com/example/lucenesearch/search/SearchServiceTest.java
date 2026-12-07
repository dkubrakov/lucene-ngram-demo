package com.example.lucenesearch.search;

import com.example.lucenesearch.api.Hit;
import com.example.lucenesearch.api.SearchResponse;
import com.example.lucenesearch.index.LuceneIndexService;
import com.example.lucenesearch.index.NGramAnalyzer;
import com.example.lucenesearch.index.NGramQueryBuilder;
import com.example.lucenesearch.model.Item;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SearchServiceTest {

    private Analyzer analyzer;
    private LuceneIndexService index;
    private SearchService searchService;

    @BeforeEach
    void setUp() throws IOException {
        analyzer = new NGramAnalyzer(2, 4);
        index = new LuceneIndexService(
                new ByteBuffersDirectory(),
                new IndexWriterConfig(analyzer).setOpenMode(IndexWriterConfig.OpenMode.CREATE));

        index.addAll(List.of(
                new Item(1, "Spring Boot and Apache Lucene",
                        "Full-text search with n-grams for fuzzy matching"),
                new Item(2, "Lucene n-gram analyzer",
                        "Indexes character n-grams and builds a BooleanQuery at search time"),
                new Item(3, "Unrelated document about cooking",
                        "A recipe for pasta with tomato sauce")));
        index.refresh();

        searchService = new SearchService(
                index, new NGramQueryBuilder(analyzer, 0.4f), analyzer, 100);
    }

    @AfterEach
    void tearDown() throws IOException {
        index.close();
        analyzer.close();
    }

    @Test
    void findsDocumentsByPartialWord() throws IOException {
        SearchResponse response = searchService.search("lucen", 10, 0f, 0.3f);

        assertThat(response.hits()).isNotEmpty();
        assertThat(response.hits())
                .extracting(Hit::id)
                .contains(1L, 2L)
                .doesNotContain(3L);
        assertThat(response.bestScore()).isGreaterThan(0f);
    }

    @Test
    void matchesWordWithMissingCharacter() throws IOException {
        SearchResponse response = searchService.search("sprin", 10, 0f, 0.2f);

        assertThat(response.hits())
                .extracting(Hit::id)
                .contains(1L);
    }

    @Test
    void highlightsWholeWords() throws IOException {
        SearchResponse response = searchService.search("spring lucene", 10, 0f, 0.2f);

        assertThat(response.hits()).isNotEmpty();
        assertThat(response.hits().getFirst().dataHighlights())
                .anyMatch(snippet -> snippet.contains("<mark>"));
    }

    @Test
    void trimsWeakHitsByRelativeScore() throws IOException {
        SearchResponse all = searchService.search("lucene", 10, 0f, 0f);
        SearchResponse bestOnly = searchService.search("lucene", 10, 0f, 0.99f);

        assertThat(bestOnly.hits().size()).isLessThanOrEqualTo(all.hits().size());
        assertThat(bestOnly.hits()).allMatch(hit -> hit.relativeScore() >= 0.99f);
    }
}
