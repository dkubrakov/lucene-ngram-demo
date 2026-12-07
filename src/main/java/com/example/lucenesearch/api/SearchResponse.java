package com.example.lucenesearch.api;

import java.util.List;

public record SearchResponse(
        List<Hit> hits,
        long totalHits,
        float bestScore,
        long tookMs) {
}
