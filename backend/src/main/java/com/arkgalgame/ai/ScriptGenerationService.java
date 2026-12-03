package com.arkgalgame.ai;

import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.paper.PaperDocument;
import com.arkgalgame.webgal.AssetManifest;
import com.arkgalgame.webgal.AssetManifestService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class ScriptGenerationService {

    private final AiChatClient aiChatClient;
    private final PromptBuilder promptBuilder;
    private final ScriptValidator scriptValidator;
    private final AssetManifestService assetManifestService;
    private final Path characterPromptFile;
    private final String model;
    private final String configuredApiKey;

    public ScriptGenerationService(AiChatClient aiChatClient,
                                   PromptBuilder promptBuilder,
                                   ScriptValidator scriptValidator,
                                   AssetManifestService assetManifestService,
                                   @Value("${app.character-prompt-file:../scripts_generator/nene.txt}") String characterPromptFile,
                                   @Value("${spring.ai.openai.chat.options.model:deepseek-chat}") String model,
                                   @Value("${spring.ai.openai.api-key:}") String configuredApiKey) {
        this.aiChatClient = aiChatClient;
        this.promptBuilder = promptBuilder;
        this.scriptValidator = scriptValidator;
        this.assetManifestService = assetManifestService;
        this.characterPromptFile = Path.of(characterPromptFile).toAbsolutePath().normalize();
        this.model = model;
        this.configuredApiKey = configuredApiKey;
    }

    public ScriptGenerationResult generate(PaperDocument paper, String rawCharacterPrompt, String figureFile) {
        return generate(paper, rawCharacterPrompt, figureFile, null);
    }

    public ScriptGenerationResult generate(PaperDocument paper, String rawCharacterPrompt, String figureFile,
                                           Integer questionCount) {
        if (configuredApiKey == null || configuredApiKey.isBlank() || "not-configured".equals(configuredApiKey)) {
            throw new BadRequestException("未配置 AI_API_KEY，无法调用大模型");
        }
        // Validate the requested count before spending an AI call on character normalization.
        promptBuilder.questionPlan(paper, questionCount);
        AssetManifest manifest = assetManifestService.load();
        String characterPrompt = rawCharacterPrompt == null || rawCharacterPrompt.isBlank()
                ? readDefaultCharacterPrompt()
                : rawCharacterPrompt;

        String normalizedPrompt = aiChatClient.complete(
                PromptBuilder.CHARACTER_SYSTEM_PROMPT,
                promptBuilder.buildCharacterNormalizationPrompt(characterPrompt));
        PromptBuilder.CharacterProfile character = promptBuilder.parseCharacterProfile(normalizedPrompt);

        String scriptPrompt = promptBuilder.buildScriptPrompt(
                paper, character, figureFile, manifest, questionCount);
        String rawScript = aiChatClient.complete(PromptBuilder.SCRIPT_SYSTEM_PROMPT, scriptPrompt);
        String script = scriptValidator.validateAndFix(rawScript);
        return new ScriptGenerationResult(script, character, model);
    }

    public boolean isAiConfigured() {
        return configuredApiKey != null
                && !configuredApiKey.isBlank()
                && !"not-configured".equals(configuredApiKey);
    }

    public String model() {
        return model;
    }

    private String readDefaultCharacterPrompt() {
        if (!Files.isRegularFile(characterPromptFile)) {
            throw new BadRequestException("默认角色提示词文件不存在：" + characterPromptFile);
        }
        try {
            return Files.readString(characterPromptFile, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new BadRequestException("读取默认角色提示词失败：" + exception.getMessage());
        }
    }

    public record ScriptGenerationResult(String script, PromptBuilder.CharacterProfile character, String model) {
    }
}
