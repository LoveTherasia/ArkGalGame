package com.arkgalgame.generation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationProgressServiceTest {

    @Test
    void tracksUpdateCompleteAndFailStates() {
        GenerationProgressService service = new GenerationProgressService();

        service.update("request-1", "parse", 5, "正在解析论文…");
        GenerationProgress running = service.get("request-1").orElseThrow();
        assertThat(running.stage()).isEqualTo("parse");
        assertThat(running.percent()).isEqualTo(5);
        assertThat(running.done()).isFalse();
        assertThat(running.failed()).isFalse();

        service.complete("request-1");
        GenerationProgress completed = service.get("request-1").orElseThrow();
        assertThat(completed.stage()).isEqualTo("done");
        assertThat(completed.percent()).isEqualTo(100);
        assertThat(completed.done()).isTrue();
        assertThat(completed.failed()).isFalse();

        service.fail("request-2", "AI 服务不可用");
        GenerationProgress failed = service.get("request-2").orElseThrow();
        assertThat(failed.stage()).isEqualTo("failed");
        assertThat(failed.done()).isTrue();
        assertThat(failed.failed()).isTrue();
        assertThat(failed.message()).isEqualTo("AI 服务不可用");

        assertThat(service.get("missing")).isEmpty();
        assertThat(service.get(" ")).isEmpty();
    }
}
