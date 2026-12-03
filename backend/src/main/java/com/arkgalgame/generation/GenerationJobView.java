package com.arkgalgame.generation;

import java.time.Instant;

public record GenerationJobView(
        String jobId,
        GenerationJobStatus status,
        String stage,
        int percent,
        String message,
        GenerationResult result,
        String error,
        Instant createdAt,
        Instant updatedAt) {
}
