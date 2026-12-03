package com.arkgalgame.api;

import com.arkgalgame.ai.ScriptGenerationService;
import com.arkgalgame.common.ApiResponse;
import com.arkgalgame.config.WebGalProperties;
import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.generation.GenerationJobService;
import com.arkgalgame.generation.GenerationJobView;
import com.arkgalgame.generation.GenerationProgress;
import com.arkgalgame.generation.GenerationProgressService;
import com.arkgalgame.generation.GenerationRecord;
import com.arkgalgame.generation.GenerationRepository;
import com.arkgalgame.generation.GenerationResult;
import com.arkgalgame.generation.GenerationService;
import com.arkgalgame.paper.PaperDocument;
import com.arkgalgame.paper.PaperParseService;
import com.arkgalgame.webgal.AssetManifest;
import com.arkgalgame.webgal.AssetManifestService;
import com.arkgalgame.webgal.WebGalService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/galgame")
public class GalGameController {

    private final PaperParseService paperParseService;
    private final GenerationService generationService;
    private final GenerationRepository generationRepository;
    private final ScriptGenerationService scriptGenerationService;
    private final AssetManifestService assetManifestService;
    private final WebGalService webGalService;
    private final WebGalProperties webGalProperties;
    private final GenerationProgressService generationProgressService;
    private final GenerationJobService generationJobService;

    public GalGameController(PaperParseService paperParseService,
                             GenerationService generationService,
                             GenerationRepository generationRepository,
                             ScriptGenerationService scriptGenerationService,
                             AssetManifestService assetManifestService,
                             WebGalService webGalService,
                             WebGalProperties webGalProperties,
                             GenerationProgressService generationProgressService,
                             GenerationJobService generationJobService) {
        this.paperParseService = paperParseService;
        this.generationService = generationService;
        this.generationRepository = generationRepository;
        this.scriptGenerationService = scriptGenerationService;
        this.assetManifestService = assetManifestService;
        this.webGalService = webGalService;
        this.webGalProperties = webGalProperties;
        this.generationProgressService = generationProgressService;
        this.generationJobService = generationJobService;
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of(
                "status", "UP",
                "model", scriptGenerationService.model(),
                "aiConfigured", scriptGenerationService.isAiConfigured(),
                "startFile", webGalProperties.normalizedStartFile().toString(),
                "timestamp", Instant.now()));
    }

    @GetMapping("/assets")
    public ApiResponse<AssetManifest> assets() {
        return ApiResponse.ok(assetManifestService.load());
    }

    @PostMapping(value = "/parse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<PaperDocument> parse(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(paperParseService.parse(file));
    }

    @PostMapping(value = "/generate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<GenerationResult> generate(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "characterPrompt", required = false) String characterPrompt,
            @RequestParam(value = "figureFile", required = false) String figureFile,
            @RequestParam(value = "questionCount", required = false) Integer questionCount,
            @RequestParam(value = "requestId", required = false) String requestId) {
        return ApiResponse.ok(
                generationService.generate(file, characterPrompt, figureFile, questionCount, requestId));
    }

    @PostMapping(value = "/generate/async", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<GenerationJobView>> generateAsync(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "characterPrompt", required = false) String characterPrompt,
            @RequestParam(value = "figureFile", required = false) String figureFile,
            @RequestParam(value = "questionCount", required = false) Integer questionCount) {
        GenerationJobView job = generationJobService.submit(file, characterPrompt, figureFile, questionCount);
        return ResponseEntity.accepted().body(ApiResponse.ok(job));
    }

    @GetMapping("/jobs/{jobId}")
    public ApiResponse<GenerationJobView> job(@PathVariable String jobId) {
        return ApiResponse.ok(generationJobService.get(jobId));
    }

    @GetMapping(value = "/jobs/{jobId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> jobEvents(@PathVariable String jobId) {
        SseEmitter emitter = generationJobService.subscribe(jobId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    @GetMapping("/progress/{requestId}")
    public ApiResponse<GenerationProgress> progress(@PathVariable String requestId) {
        return ApiResponse.ok(generationProgressService.get(requestId)
                .orElseThrow(() -> new BadRequestException("生成任务不存在或已过期")));
    }

    @GetMapping("/script")
    public ApiResponse<WebGalService.ScriptFile> script() {
        return ApiResponse.ok(webGalService.readScript());
    }

    @GetMapping(value = "/script/raw", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> rawScript() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
                .body(webGalService.readScript().content());
    }

    @GetMapping("/history")
    public ApiResponse<List<GenerationSummary>> history() {
        List<GenerationSummary> summaries = generationRepository.findTop20ByOrderByCreatedAtDesc().stream()
                .map(GenerationSummary::from)
                .toList();
        return ApiResponse.ok(summaries);
    }

    public record GenerationSummary(
            Long id,
            String paperTitle,
            String sourceName,
            String model,
            int scriptLength,
            long durationMs,
            Instant createdAt) {

        public static GenerationSummary from(GenerationRecord record) {
            return new GenerationSummary(
                    record.getId(),
                    record.getPaperTitle(),
                    record.getSourceName(),
                    record.getModel(),
                    record.getScriptLength(),
                    record.getDurationMs(),
                    record.getCreatedAt());
        }
    }
}
