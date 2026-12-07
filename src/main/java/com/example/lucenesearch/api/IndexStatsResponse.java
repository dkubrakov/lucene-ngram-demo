package com.example.lucenesearch.api;

public record IndexStatsResponse(int documents, long indexBytes, long heapUsedBytes) {
}
