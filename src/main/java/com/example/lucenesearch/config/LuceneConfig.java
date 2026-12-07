package com.example.lucenesearch.config;

import com.example.lucenesearch.index.NGramAnalyzer;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Lucene-компоненты. Индекс живёт только в heap: {@link ByteBuffersDirectory}
 * является in-memory заменой удалённого RAMDirectory.
 *
 * <p>Порядок уничтожения: LuceneIndexService (SearcherManager + IndexWriter)
 * закрывается раньше Directory, так как зависит от него.</p>
 */
@Configuration(proxyBeanMethods = false)
public class LuceneConfig {

    @Bean(destroyMethod = "close")
    Directory luceneDirectory() {
        return new ByteBuffersDirectory();
    }

    @Bean(destroyMethod = "close")
    Analyzer ngramAnalyzer(
            @Value("${app.lucene.ngram.min:2}") int minGram,
            @Value("${app.lucene.ngram.max:4}") int maxGram) {
        return new NGramAnalyzer(minGram, maxGram);
    }

    @Bean
    IndexWriterConfig indexWriterConfig(
            Analyzer analyzer,
            @Value("${app.lucene.ram-buffer-mb:64}") int ramBufferMb) {
        return new IndexWriterConfig(analyzer)
                .setOpenMode(IndexWriterConfig.OpenMode.CREATE) // директория всегда пустая
                .setRAMBufferSizeMB(ramBufferMb);
    }
}
