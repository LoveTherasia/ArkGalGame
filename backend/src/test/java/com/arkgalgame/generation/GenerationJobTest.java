package com.arkgalgame.generation;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationJobTest {

    @Test
    void transitionsFromQueuedToSucceeded() {
        GenerationJob job = new GenerationJob("job-1");
        assertThat(job.view().status()).isEqualTo(GenerationJobStatus.QUEUED);

        job.markRunning();
        job.updateProgress(new GenerationProgress(
                "job-1", "ai", 25, "AI 正在生成剧本…", false, false, Instant.now()));
        GenerationJobView running = job.view();
        assertThat(running.status()).isEqualTo(GenerationJobStatus.RUNNING);
        assertThat(running.stage()).isEqualTo("ai");
        assertThat(running.percent()).isEqualTo(25);

        GenerationResult result = new GenerationResult(
                1L, "测试论文", "paper.txt", "deepseek-chat", "end;", "start.txt", 4, 100, Instant.now());
        job.succeed(result);
        GenerationJobView succeeded = job.view();
        assertThat(succeeded.status()).isEqualTo(GenerationJobStatus.SUCCEEDED);
        assertThat(succeeded.stage()).isEqualTo("done");
        assertThat(succeeded.percent()).isEqualTo(100);
        assertThat(succeeded.result().script()).isEqualTo("end;");
        assertThat(job.isTerminal()).isTrue();
    }

    @Test
    void terminalJobCannotBeOverwritten() {
        GenerationJob job = new GenerationJob("job-2");
        job.fail("AI 服务不可用");
        job.succeed(new GenerationResult(
                1L, "测试论文", "paper.txt", "deepseek-chat", "end;", "start.txt", 4, 100, Instant.now()));

        GenerationJobView view = job.view();
        assertThat(view.status()).isEqualTo(GenerationJobStatus.FAILED);
        assertThat(view.error()).isEqualTo("AI 服务不可用");
        assertThat(view.result()).isNull();
    }
}
