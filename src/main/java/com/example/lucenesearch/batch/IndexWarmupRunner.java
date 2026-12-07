package com.example.lucenesearch.batch;

import com.example.lucenesearch.index.LuceneIndexService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * In-memory индекс пуст после каждого рестарта, поэтому наполняем его при старте
 * приложения. Приложение не начнёт принимать запросы, пока job не завершится.
 */
@Component
@ConditionalOnProperty(name = "app.import.on-startup", havingValue = "true", matchIfMissing = true)
public class IndexWarmupRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IndexWarmupRunner.class);

    private final LuceneIndexService index;
    private final JobOperator jobOperator;
    private final Job importJob;

    public IndexWarmupRunner(LuceneIndexService index, JobOperator jobOperator, Job importJob) {
        this.index = index;
        this.jobOperator = jobOperator;
        this.importJob = importJob;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (index.docCount() > 0) {
            return;
        }

        JobExecution execution = jobOperator.start(
                importJob,
                new JobParametersBuilder()
                        .addLong("run.id", System.nanoTime())
                        .toJobParameters());

        if (!"COMPLETED".equals(execution.getStatus().name())) {
            throw new IllegalStateException("Index import failed: " + execution.getStatus());
        }

        log.info("In-memory Lucene index ready: {} docs, {} MB of index files",
                index.docCount(), index.indexBytes() / (1024 * 1024));
    }
}
