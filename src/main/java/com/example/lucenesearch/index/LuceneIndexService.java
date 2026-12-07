package com.example.lucenesearch.index;

import com.example.lucenesearch.model.Item;
import jakarta.annotation.PreDestroy;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.LongPoint;
import org.apache.lucene.document.NumericDocValuesField;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.SearcherManager;
import org.apache.lucene.store.Directory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Единственный писатель в индекс + near-real-time читатели.
 *
 * <p>Коммит не используется: {@link SearcherManager#maybeRefreshBlocking()} открывает
 * NRT-ридер прямо у IndexWriter, поэтому добавленные документы сразу видны поиску.
 * Коммит имел бы смысл только для durability, а in-memory индекс и так теряется
 * при рестарте.</p>
 */
@Component
public class LuceneIndexService implements AutoCloseable {

    public static final String ID = "id";
    public static final String DATA = "data";
    public static final String DESCRIPTION = "description";

    private final Directory directory;
    private final IndexWriter writer;
    private final SearcherManager searcherManager;
    private final AtomicBoolean closed = new AtomicBoolean();

    public LuceneIndexService(Directory directory, IndexWriterConfig indexWriterConfig) throws IOException {
        this.directory = directory;
        this.writer = new IndexWriter(directory, indexWriterConfig);
        this.searcherManager = new SearcherManager(writer, null);
    }

    public void addAll(Collection<? extends Item> items) throws IOException {
        if (items.isEmpty()) {
            return;
        }
        List<Document> documents = items.stream()
                .map(LuceneIndexService::toDocument)
                .toList();
        writer.addDocuments(documents);
    }

    /** Делает добавленные документы видимыми для поиска (без commit). */
    public void refresh() throws IOException {
        searcherManager.maybeRefreshBlocking();
    }

    public void recreate() throws IOException {
        writer.deleteAll();
        refresh();
    }

    public int docCount() throws IOException {
        IndexSearcher searcher = searcherManager.acquire();
        try {
            return searcher.getIndexReader().numDocs();
        } finally {
            searcherManager.release(searcher);
        }
    }

    /** Занято байт под файлы индекса: сегменты, словари, postings, stored fields. */
    public long indexBytes() throws IOException {
        long total = 0;
        for (String file : directory.listAll()) {
            total += directory.fileLength(file);
        }
        return total;
    }

    public IndexSearcher acquireSearcher() throws IOException {
        return searcherManager.acquire();
    }

    public void releaseSearcher(IndexSearcher searcher) throws IOException {
        searcherManager.release(searcher);
    }

    private static Document toDocument(Item item) {
        Document doc = new Document();

        doc.add(new LongPoint(ID, item.id()));
        doc.add(new StoredField(ID, item.id()));
        doc.add(new NumericDocValuesField(ID, item.id()));

        doc.add(new TextField(DATA, nullToEmpty(item.data()), Field.Store.YES));
        doc.add(new TextField(DESCRIPTION, nullToEmpty(item.description()), Field.Store.YES));

        return doc;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    @PreDestroy
    @Override
    public void close() throws IOException {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            searcherManager.close();
        } finally {
            writer.close(); // Directory закроет Spring (destroyMethod = "close")
        }
    }
}
