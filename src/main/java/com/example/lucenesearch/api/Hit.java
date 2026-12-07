package com.example.lucenesearch.api;

import java.util.List;

public record Hit(
        long id,
        float score,
        float relativeScore,
        String data,
        String description,
        List<String> dataHighlights,
        List<String> descriptionHighlights) {
}
