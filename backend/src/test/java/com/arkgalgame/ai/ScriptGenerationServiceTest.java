package com.arkgalgame.ai;

import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.paper.PaperDocument;
import com.arkgalgame.webgal.AssetManifestService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScriptGenerationServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void normalizesCharacterAndValidatesGeneratedScript() {
        AiChatClient client = (systemPrompt, userPrompt) -> {
            if (systemPrompt.contains("角色设定师")) {
                return """
                        角色名称: 诺艾尔
                        角色定位: 西风骑士团女仆
                        说话风格: 温和恭敬
                        常用语气词: 好的、请交给我吧
                        """;
            }
            return "```\n诺艾尔:前辈，你好\nend\n```";
        };
        ScriptGenerationService service = new ScriptGenerationService(
                client,
                new PromptBuilder(),
                new ScriptValidator(),
                new AssetManifestService(
                        new com.arkgalgame.config.WebGalProperties(
                                tempDir.toString(), tempDir.resolve("scene/start.txt").toString(), "."),
                        new ObjectMapper()),
                "missing-nene.txt",
                "deepseek-chat",
                "test-key");

        PaperDocument paper = new PaperDocument(
                "paper.txt", "txt", "测试论文", "摘要", "正文", 1, 2);
        ScriptGenerationService.ScriptGenerationResult result =
                service.generate(paper, "原始角色提示词", "stand.png");

        assertThat(result.character().name()).isEqualTo("诺艾尔");
        assertThat(result.script()).startsWith("setVar:score=0;");
        assertThat(result.script()).contains("诺艾尔:前辈，你好;");
        assertThat(result.script()).endsWith("end;");
        assertThat(result.model()).isEqualTo("deepseek-chat");
    }

    @Test
    void rejectsWhenApiKeyIsMissing() {
        ScriptGenerationService service = new ScriptGenerationService(
                (systemPrompt, userPrompt) -> "unused",
                new PromptBuilder(),
                new ScriptValidator(),
                new AssetManifestService(
                        new com.arkgalgame.config.WebGalProperties(
                                tempDir.toString(), tempDir.resolve("scene/start.txt").toString(), "."),
                        new ObjectMapper()),
                "missing-nene.txt",
                "deepseek-chat",
                "not-configured");

        PaperDocument paper = new PaperDocument(
                "paper.txt", "txt", "测试论文", "摘要", "正文", 1, 2);

        assertThatThrownBy(() -> service.generate(paper, "原始角色提示词", null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("AI_API_KEY");
        assertThat(service.isAiConfigured()).isFalse();
    }
}
