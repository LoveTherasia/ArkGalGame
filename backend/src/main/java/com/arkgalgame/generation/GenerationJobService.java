package com.arkgalgame.generation;

import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.common.TooManyRequestsException;
import com.arkgalgame.paper.PaperParseService;
import com.arkgalgame.paper.PaperUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class GenerationJobService {

    private static final Logger log = LoggerFactory.getLogger(GenerationJobService.class);

    private final GenerationService generationService;
    private final GenerationProgressService progressService;
    private final PaperParseService paperParseService;
    private final ThreadPoolTaskExecutor executor;
    private final int maxJobs;
    private final Duration ttl;
    private final long emitterTimeoutMs;

    private final Map<String, GenerationJob> jobs = new ConcurrentHashMap<>();

    public GenerationJobService(GenerationService generationService,
                                GenerationProgressService progressService,
                                PaperParseService paperParseService,
                                @Qualifier("generationExecutor") ThreadPoolTaskExecutor executor,
                                @Value("${app.jobs.max-jobs:100}") int maxJobs,
                                @Value("${app.jobs.ttl-minutes:30}") long ttlMinutes,
                                @Value("${app.jobs.emitter-timeout-ms:1800000}") long emitterTimeoutMs) {
        this.generationService = generationService;
        this.progressService = progressService;
        this.paperParseService = paperParseService;
        this.executor = executor;
        this.maxJobs = Math.max(1, maxJobs);
        this.ttl = Duration.ofMinutes(Math.max(1, ttlMinutes));
        this.emitterTimeoutMs = Math.max(60_000, emitterTimeoutMs);
        this.progressService.addListener(this::onProgress);
    }

    public GenerationJobView submit(MultipartFile file, String characterPrompt, String figureFile,
                                    Integer questionCount) {
        if (file == null) {
            throw new BadRequestException("请上传论文文件");
        }
        try {
            PaperUpload upload = new PaperUpload(file.getBytes(), file.getOriginalFilename(), file.getSize());
            return submit(upload, characterPrompt, figureFile, questionCount);
        } catch (IOException exception) {
            throw new BadRequestException("读取上传文件失败：" + exception.getMessage());
        }
    }

    public GenerationJobView submit(PaperUpload upload, String characterPrompt, String figureFile,
                                    Integer questionCount) {
        paperParseService.validate(upload);
        cleanupExpiredJobs();
        if (jobs.size() >= maxJobs) {
            removeOldestTerminalJob();
        }
        if (jobs.size() >= maxJobs) {
            throw new TooManyRequestsException("生成任务过多，请稍后重试");
        }

        String jobId = UUID.randomUUID().toString();
        GenerationJob job = new GenerationJob(jobId);
        jobs.put(jobId, job);
        try {
            executor.execute(() -> run(job, upload, characterPrompt, figureFile, questionCount));
        } catch (TaskRejectedException exception) {
            jobs.remove(jobId);
            throw new TooManyRequestsException("生成队列已满，请稍后重试");
        }
        log.info("Queued generation job {} for {} ({} bytes)", jobId, upload.fileName(), upload.size());
        return job.view();
    }

    public GenerationJobView get(String jobId) {
        return requireJob(jobId).view();
    }

    public SseEmitter subscribe(String jobId) {
        GenerationJob job = requireJob(jobId);
        SseEmitter emitter = new SseEmitter(emitterTimeoutMs);
        job.addEmitter(emitter);
        emitter.onCompletion(() -> job.removeEmitter(emitter));
        emitter.onTimeout(() -> {
            job.removeEmitter(emitter);
            emitter.complete();
        });
        emitter.onError(exception -> job.removeEmitter(emitter));
        try {
            emitter.send(SseEmitter.event()
                    .name("snapshot")
                    .data(job.view(), MediaType.APPLICATION_JSON));
            if (job.isTerminal()) {
                emitter.send(SseEmitter.event()
                        .name(job.view().status() == GenerationJobStatus.FAILED ? "error" : "done")
                        .data(job.view(), MediaType.APPLICATION_JSON));
                emitter.complete();
            }
        } catch (IOException | IllegalStateException exception) {
            job.removeEmitter(emitter);
            emitter.completeWithError(exception);
        }
        return emitter;
    }

    private void run(GenerationJob job, PaperUpload upload, String characterPrompt, String figureFile,
                     Integer questionCount) {
        job.markRunning();
        publish(job, "progress", job.view());
        try {
            GenerationResult result = generationService.generate(
                    upload, characterPrompt, figureFile, questionCount, job.jobId());
            if (job.isTerminal()) {
                log.info("Generation job {} finished after timeout/cleanup; result ignored", job.jobId());
                return;
            }
            job.succeed(result);
            publish(job, "done", job.view());
            log.info("Generation job {} succeeded ({} script chars)", job.jobId(), result.script().length());
        } catch (Exception exception) {
            if (job.isTerminal()) {
                log.warn("Generation job {} failed after timeout/cleanup; error ignored: {}",
                        job.jobId(), exception.getMessage());
                return;
            }
            String message = exception.getMessage() == null || exception.getMessage().isBlank()
                    ? exception.getClass().getSimpleName()
                    : exception.getMessage();
            job.fail(message);
            publish(job, "error", job.view());
            log.warn("Generation job {} failed: {}", job.jobId(), message);
        } finally {
            job.completeEmitters();
        }
    }

    private void onProgress(GenerationProgress progress) {
        GenerationJob job = jobs.get(progress.requestId());
        if (job == null || job.isTerminal()) {
            return;
        }
        job.updateProgress(progress);
        publish(job, "progress", job.view());
    }

    private void publish(GenerationJob job, String eventName, GenerationJobView view) {
        job.send(eventName, view);
        if ("done".equals(eventName) || "error".equals(eventName)) {
            job.completeEmitters();
        }
    }

    private GenerationJob requireJob(String jobId) {
        GenerationJob job = jobs.get(jobId);
        if (job == null) {
            throw new BadRequestException("生成任务不存在或已过期");
        }
        return job;
    }

    private void removeOldestTerminalJob() {
        jobs.values().stream()
                .filter(GenerationJob::isTerminal)
                .min(Comparator.comparing(GenerationJob::updatedAt))
                .ifPresent(job -> {
                    jobs.remove(job.jobId());
                    job.completeEmitters();
                });
    }

    @Scheduled(fixedDelayString = "${app.jobs.cleanup-ms:60000}")
    public void cleanupExpiredJobs() {
        Instant threshold = Instant.now().minus(ttl);
        for (GenerationJob job : jobs.values()) {
            if (job.updatedAt().isAfter(threshold)) {
                continue;
            }
            if (!job.isTerminal()) {
                job.fail("任务超时，请重新生成");
                publish(job, "error", job.view());
            }
            jobs.remove(job.jobId());
            job.completeEmitters();
        }
    }

    @Scheduled(fixedDelayString = "${app.jobs.heartbeat-ms:15000}")
    public void heartbeat() {
        jobs.values().stream()
                .filter(GenerationJob::hasEmitters)
                .forEach(GenerationJob::ping);
    }
}
