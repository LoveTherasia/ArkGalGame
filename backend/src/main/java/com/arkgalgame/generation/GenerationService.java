package com.arkgalgame.generation;

import com.arkgalgame.ai.ScriptGenerationService;
import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.paper.PaperDocument;
import com.arkgalgame.paper.PaperParseService;
import com.arkgalgame.paper.PaperUpload;
import com.arkgalgame.webgal.AssetManifest;
import com.arkgalgame.webgal.AssetManifestService;
import com.arkgalgame.webgal.WebGalService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Path;

@Service
public class GenerationService {

    private final PaperParseService paperParseService;
    private final ScriptGenerationService scriptGenerationService;
    private final AssetManifestService assetManifestService;
    private final WebGalService webGalService;
    private final GenerationRepository generationRepository;
    private final GenerationProgressService progressService;

    public GenerationService(PaperParseService paperParseService,
                             ScriptGenerationService scriptGenerationService,
                             AssetManifestService assetManifestService,
                             WebGalService webGalService,
                             GenerationRepository generationRepository,
                             GenerationProgressService progressService) {
        this.paperParseService = paperParseService;
        this.scriptGenerationService = scriptGenerationService;
        this.assetManifestService = assetManifestService;
        this.webGalService = webGalService;
        this.generationRepository = generationRepository;
        this.progressService = progressService;
    }

    @Transactional
    public GenerationResult generate(MultipartFile file, String characterPrompt, String figureFile) {
        return generate(file, characterPrompt, figureFile, null, null);
    }

    @Transactional
    public GenerationResult generate(MultipartFile file, String characterPrompt, String figureFile,
                                     String requestId) {
        return generate(file, characterPrompt, figureFile, null, requestId);
    }

    @Transactional
    public GenerationResult generate(MultipartFile file, String characterPrompt, String figureFile,
                                     Integer questionCount, String requestId) {
        if (file == null) {
            throw new BadRequestException("请上传论文文件");
        }
        try {
            return generate(new PaperUpload(file.getBytes(), file.getOriginalFilename(), file.getSize()),
                    characterPrompt, figureFile, questionCount, requestId);
        } catch (IOException exception) {
            throw new BadRequestException("读取上传文件失败：" + exception.getMessage());
        }
    }

    @Transactional
    public GenerationResult generate(PaperUpload upload, String characterPrompt, String figureFile,
                                     Integer questionCount, String requestId) {
        long startedAt = System.currentTimeMillis();
        try {
            progressService.update(requestId, "parse", 5, "正在解析论文…");
            PaperDocument paper = paperParseService.parse(upload);

            progressService.update(requestId, "assets", 15, "论文解析完成，正在读取 WebGAL 素材…");
            AssetManifest manifest = assetManifestService.load();
            webGalService.validateFigure(figureFile, manifest);

            progressService.update(requestId, "ai", 25, "AI 正在生成角色设定与剧本…");
            ScriptGenerationService.ScriptGenerationResult generated =
                    scriptGenerationService.generate(paper, characterPrompt, figureFile, questionCount);

            progressService.update(requestId, "write", 85, "正在写入 start.txt…");
            Path outputPath = webGalService.writeScript(generated.script());
            long durationMs = System.currentTimeMillis() - startedAt;

            GenerationRecord record = generationRepository.save(new GenerationRecord(
                    paper.title(),
                    paper.sourceName(),
                    generated.model(),
                    outputPath.toString(),
                    generated.script().length(),
                    durationMs));
            progressService.complete(requestId);
            return new GenerationResult(
                    record.getId(),
                    record.getPaperTitle(),
                    record.getSourceName(),
                    record.getModel(),
                    generated.script(),
                    record.getOutputPath(),
                    record.getScriptLength(),
                    record.getDurationMs(),
                    record.getCreatedAt());
        } catch (RuntimeException exception) {
            progressService.fail(requestId, exception.getMessage());
            throw exception;
        }
    }
}
