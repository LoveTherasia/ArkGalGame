package com.arkgalgame.generation;

import java.time.Instant;

public record GenerationResult(
        Long id,
        String paperTitle,
        String sourceName,
        String model,
        String script,
        String outputPath,
        int scriptLength,
        long durationMs,
        Instant createdAt) {
}
