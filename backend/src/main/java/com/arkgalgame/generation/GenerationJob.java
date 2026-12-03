package com.arkgalgame.generation;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Mutable in-memory state for one asynchronous generation job.
 *
 * <p>SSE emitters are owned by the job so progress updates and heartbeats can
 * be sent from the worker thread or the scheduler thread safely.</p>
 */
public final class GenerationJob {

    private final String jobId;
    private final Instant createdAt;
    private final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final Object emitterLock = new Object();

    private volatile GenerationJobStatus status = GenerationJobStatus.QUEUED;
    private volatile String stage = "queued";
    private volatile int percent = 0;
    private volatile String message = "已进入生成队列";
    private volatile GenerationResult result;
    private volatile String error;
    private volatile Instant updatedAt = Instant.now();

    public GenerationJob(String jobId) {
        this.jobId = jobId;
        this.createdAt = Instant.now();
    }

    public String jobId() {
        return jobId;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public boolean isTerminal() {
        return status == GenerationJobStatus.SUCCEEDED || status == GenerationJobStatus.FAILED;
    }

    public synchronized void markRunning() {
        if (isTerminal()) {
            return;
        }
        status = GenerationJobStatus.RUNNING;
        stage = "parse";
        percent = 0;
        message = "正在启动生成任务…";
        updatedAt = Instant.now();
    }

    public synchronized void updateProgress(GenerationProgress progress) {
        if (isTerminal()) {
            return;
        }
        status = GenerationJobStatus.RUNNING;
        stage = progress.stage();
        percent = progress.percent();
        message = progress.message();
        updatedAt = Instant.now();
    }

    public synchronized void succeed(GenerationResult result) {
        if (isTerminal()) {
            return;
        }
        status = GenerationJobStatus.SUCCEEDED;
        stage = "done";
        percent = 100;
        message = "生成完成";
        this.result = result;
        this.error = null;
        updatedAt = Instant.now();
    }

    public synchronized void fail(String error) {
        if (isTerminal()) {
            return;
        }
        status = GenerationJobStatus.FAILED;
        stage = "failed";
        percent = 100;
        message = error == null || error.isBlank() ? "生成失败" : error;
        this.error = message;
        updatedAt = Instant.now();
    }

    public GenerationJobView view() {
        return new GenerationJobView(
                jobId,
                status,
                stage,
                percent,
                message,
                result,
                error,
                createdAt,
                updatedAt);
    }

    public void addEmitter(SseEmitter emitter) {
        emitters.add(emitter);
    }

    public void removeEmitter(SseEmitter emitter) {
        emitters.remove(emitter);
    }

    public boolean hasEmitters() {
        return !emitters.isEmpty();
    }

    public void send(String eventName, Object data) {
        synchronized (emitterLock) {
            for (SseEmitter emitter : List.copyOf(emitters)) {
                try {
                    emitter.send(SseEmitter.event()
                            .name(eventName)
                            .data(data, MediaType.APPLICATION_JSON));
                } catch (IOException | IllegalStateException exception) {
                    emitters.remove(emitter);
                    completeQuietly(emitter);
                }
            }
        }
    }

    public void ping() {
        synchronized (emitterLock) {
            for (SseEmitter emitter : List.copyOf(emitters)) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException exception) {
                    emitters.remove(emitter);
                    completeQuietly(emitter);
                }
            }
        }
    }

    public void completeEmitters() {
        synchronized (emitterLock) {
            for (SseEmitter emitter : List.copyOf(emitters)) {
                completeQuietly(emitter);
            }
            emitters.clear();
        }
    }

    private void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // The client already disconnected.
        }
    }
}
