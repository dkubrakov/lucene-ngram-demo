package com.example.lucenesearch.batch;

import com.example.lucenesearch.index.LuceneIndexService;
import com.example.lucenesearch.model.Item;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.batch.infrastructure.item.file.FlatFileItemReader;
import org.springframework.batch.infrastructure.item.file.mapping.DefaultLineMapper;
import org.springframework.batch.infrastructure.item.file.transform.DelimitedLineTokenizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;

import java.nio.charset.StandardCharsets;

/**
 * CSV (id,data,description) -> Lucene, чанками.
 *
 * <p>Так как индекс in-memory, коммит не нужен: writer после каждого чанка
 * вызывает refresh() и результаты сразу доступны поиску.</p>
 */
@Configuration(proxyBeanMethods = false)
public class BatchConfig {

    @Bean
    ItemReader<Item> itemReader(@Value("${app.import.csv}") String csvPath) {
        DelimitedLineTokenizer tokenizer = new DelimitedLineTokenizer();
        tokenizer.setNames("id", "data", "description");
        tokenizer.setDelimiter(",");
        tokenizer.setQuoteCharacter('"');

        DefaultLineMapper<Item> lineMapper = new DefaultLineMapper<>();
        lineMapper.setLineTokenizer(tokenizer);
        lineMapper.setFieldSetMapper(fieldSet -> new Item(
                fieldSet.readLong("id"),
                fieldSet.readString("data"),
                fieldSet.readString("description")));

        FlatFileItemReader<Item> reader = new FlatFileItemReader<>(
                new FileSystemResource(csvPath), lineMapper);
        reader.setName("itemCsvReader");
        reader.setLinesToSkip(1);
        reader.setEncoding(StandardCharsets.UTF_8.name());
        return reader;
    }

    @Bean
    ItemWriter<Item> luceneItemWriter(LuceneIndexService index) {
        return chunk -> {
            if (chunk.getItems().isEmpty()) {
                return;
            }
            index.addAll(chunk.getItems());
            index.refresh();
        };
    }

    @Bean
    Step importStep(JobRepository jobRepository,
                    ItemReader<Item> itemReader,
                    ItemWriter<Item> luceneItemWriter) {
        return new StepBuilder("luceneIndexStep", jobRepository)
                .<Item, Item>chunk(5_000)
                .reader(itemReader)
                .writer(luceneItemWriter)
                .build();
    }

    @Bean
    Job importJob(JobRepository jobRepository, Step importStep) {
        return new JobBuilder("importJob", jobRepository)
                .start(importStep)
                .build();
    }
}
