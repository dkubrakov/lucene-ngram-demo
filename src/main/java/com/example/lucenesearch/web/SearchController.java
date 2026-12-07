package com.example.lucenesearch.web;

import com.example.lucenesearch.api.IndexStatsResponse;
import com.example.lucenesearch.api.ReindexResponse;
import com.example.lucenesearch.api.SearchResponse;
import com.example.lucenesearch.index.LuceneIndexService;
import com.example.lucenesearch.search.SearchService;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
@RequestMapping("/api")
public class SearchController {

    private final SearchService searchService;
    private final LuceneIndexService index;
    private final JobOperator jobOperator;
    private final Job importJob;

    public SearchController(SearchService searchService,
                            LuceneIndexService index,
                            JobOperator jobOperator,
                            Job importJob) {
        this.searchService = searchService;
        this.index = index;
        this.jobOperator = jobOperator;
        this.importJob = importJob;
    }

    @GetMapping("/search")
    public SearchResponse search(
            @RequestParam("q") String q,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") float minScore,
            @RequestParam(defaultValue = "0.35") float minRelativeScore) throws IOException {

        return searchService.search(q, limit, minScore, minRelativeScore);
    }

    @GetMapping("/admin/stats")
    public IndexStatsResponse stats() throws IOException {
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        return new IndexStatsResponse(index.docCount(), index.indexBytes(), used);
    }

    @PostMapping("/admin/reindex")
    public ReindexResponse reindex() throws Exception {
        index.recreate();

        JobExecution execution = jobOperator.start(
                importJob,
                new JobParametersBuilder()
                        .addLong("run.id", System.nanoTime())
                        .toJobParameters());

        return new ReindexResponse(execution.getId(), execution.getStatus().name());
    }
}
