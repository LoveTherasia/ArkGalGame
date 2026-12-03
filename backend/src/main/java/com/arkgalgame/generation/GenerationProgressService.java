package com.arkgalgame.generation;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * In-memory progress tracker shared by the synchronous and asynchronous
 * generation paths.
 *
 * <p>Sync generation exposes the progress through
 * {@code GET /api/galgame/progress/{requestId}}. Async jobs use the same
 * request id as their job id and forward updates to the SSE stream. Entries
 * expire after ten minutes.</p>
 */
@Service
public class GenerationProgressService {

    private static final Duration RETENTION = Duration.ofMinutes(10);

    private final ConcurrentMap<String, GenerationProgress> progress = new ConcurrentHashMap<>();
    private final List<Consumer<GenerationProgress>> listeners = new CopyOnWriteArrayList<>();

    public void addListener(Consumer<GenerationProgress> listener) {
        listeners.add(listener);
    }

    public void update(String requestId, String stage, int percent, String message) {
        if (!validRequestId(requestId)) {
            return;
        }
        cleanup();
        int safePercent = Math.max(0, Math.min(99, percent));
        GenerationProgress current = new GenerationProgress(
                requestId,
                stage,
                safePercent,
                hasText(message) ? message : stage,
                false,
                false,
                Instant.now());
        progress.put(requestId, current);
        publish(current);
    }

    public void complete(String requestId) {
        if (!validRequestId(requestId)) {
            return;
        }
        cleanup();
        GenerationProgress current = new GenerationProgress(
                requestId,
                "done",
                100,
                "生成完成",
                true,
                false,
                Instant.now());
        progress.put(requestId, current);
        publish(current);
    }

    public void fail(String requestId, String message) {
        if (!validRequestId(requestId)) {
            return;
        }
        cleanup();
        GenerationProgress current = new GenerationProgress(
                requestId,
                "failed",
                100,
                hasText(message) ? message : "生成失败",
                true,
                true,
                Instant.now());
        progress.put(requestId, current);
        publish(current);
    }

    public Optional<GenerationProgress> get(String requestId) {
        if (!validRequestId(requestId)) {
            return Optional.empty();
        }
        cleanup();
        return Optional.ofNullable(progress.get(requestId));
    }

    private void publish(GenerationProgress current) {
        for (Consumer<GenerationProgress> listener : listeners) {
            try {
                listener.accept(current);
            } catch (RuntimeException ignored) {
                // A broken listener must not break the generation itself.
            }
        }
    }

    private boolean validRequestId(String value) {
        return hasText(value) && value.length() <= 128;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private void cleanup() {
        Instant threshold = Instant.now().minus(RETENTION);
        progress.entrySet().removeIf(entry -> entry.getValue().updatedAt().isBefore(threshold));
    }
}
