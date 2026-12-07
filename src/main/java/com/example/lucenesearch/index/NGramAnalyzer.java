package com.example.lucenesearch.index;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.ngram.NGramTokenFilter;
import org.apache.lucene.analysis.standard.StandardTokenizer;

/**
 * StandardTokenizer + LowerCaseFilter + NGramTokenFilter.
 *
 * <p>{@link NGramTokenFilter} сохраняет offsets исходных слов, поэтому highlighter
 * подсвечивает целые слова, а не отдельные n-граммы.</p>
 */
public final class NGramAnalyzer extends Analyzer {

    private final int minGram;
    private final int maxGram;

    public NGramAnalyzer(int minGram, int maxGram) {
        if (minGram < 1 || maxGram < minGram) {
            throw new IllegalArgumentException("Invalid n-gram range: " + minGram + ".." + maxGram);
        }
        this.minGram = minGram;
        this.maxGram = maxGram;
    }

    @Override
    protected TokenStreamComponents createComponents(String fieldName) {
        Tokenizer tokenizer = new StandardTokenizer();
        TokenStream stream = new LowerCaseFilter(tokenizer);
        stream = new NGramTokenFilter(stream, minGram, maxGram, false);
        return new TokenStreamComponents(tokenizer, stream);
    }
}
