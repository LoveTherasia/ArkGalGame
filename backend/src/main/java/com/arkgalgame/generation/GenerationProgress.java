package com.arkgalgame.generation;

import java.time.Instant;

/**
 * Progress of one generation request. The entry is kept for a short time after
 * completion so the browser can render the final state without racing the
 * synchronous /generate response.
 */
public record GenerationProgress(
        String requestId,
        String stage,
        int percent,
        String message,
        boolean done,
        boolean failed,
        Instant updatedAt) {
}
