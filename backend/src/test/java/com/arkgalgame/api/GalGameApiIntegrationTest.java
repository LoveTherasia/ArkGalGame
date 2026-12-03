package com.arkgalgame.api;

import com.arkgalgame.ai.AiChatClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GalGameApiIntegrationTest {

    private static final String API_KEY = "test-key";
    private static final Path GAME_ROOT;

    static {
        try {
            GAME_ROOT = Files.createTempDirectory("arkgalgame-api-test");
            Files.createDirectories(GAME_ROOT.resolve("scene"));
            Files.writeString(GAME_ROOT.resolve("assets_manifest.json"), """
                    {
                      "figures": ["stand.png", "character.jpg"],
                      "backgrounds": ["bg_classroom.png", "bg.png"],
                      "bgm": ["s_Title.mp3"],
                      "effects": ["rain", "snow"]
                    }
                    """);
            Files.writeString(GAME_ROOT.resolve("nene.txt"), """
                    角色名称: 诺艾尔
                    角色定位: 西风骑士团女仆
                    说话风格: 温和恭敬
                    常用语气词: 好的、请交给我吧
                    """);
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.webgal.game-root", GAME_ROOT::toString);
        registry.add("app.webgal.start-file", () -> GAME_ROOT.resolve("scene/start.txt").toString());
        registry.add("app.character-prompt-file", () -> GAME_ROOT.resolve("nene.txt").toString());
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:arkgalgame-test;DB_CLOSE_DELAY=-1");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.ai.openai.api-key", () -> "test-key");
        registry.add("app.security.api-key", () -> API_KEY);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiChatClient aiChatClient;

    @BeforeEach
    void setUpAi() {
        when(aiChatClient.complete(anyString(), anyString())).thenAnswer(invocation -> {
            String systemPrompt = invocation.getArgument(0);
            if (systemPrompt.contains("角色设定师")) {
                return """
                        角色名称: 诺艾尔
                        角色定位: 西风骑士团女仆
                        说话风格: 温和恭敬
                        常用语气词: 好的、请交给我吧
                        """;
            }
            return "诺艾尔:前辈，欢迎来到测试。\nend;";
        });
    }

    @Test
    void healthAndAssetsArePublic() throws Exception {
        mockMvc.perform(get("/api/galgame/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.aiConfigured").value(true));

        mockMvc.perform(get("/api/galgame/assets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.figures[0]").value("stand.png"));
    }

    @Test
    void actuatorHealthIsUpWithoutRedis() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void generateRequiresApiKey() throws Exception {
        MockMultipartFile file = paperFile();

        mockMvc.perform(multipart("/api/galgame/generate").file(file))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void fullGenerationFlowWritesWebGalScript() throws Exception {
        MockMultipartFile file = paperFile();
        String requestId = "integration-request-1";

        mockMvc.perform(multipart("/api/galgame/parse")
                        .file(file)
                        .header("X-API-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("测试论文"))
                .andExpect(jsonPath("$.data.abstract", containsString("测试摘要")));

        String response = mockMvc.perform(multipart("/api/galgame/generate")
                        .file(file)
                        .param("characterPrompt", "角色名称: 诺艾尔\n角色定位: 女仆\n说话风格: 温和")
                        .param("figureFile", "stand.png")
                        .param("questionCount", "6")
                        .param("requestId", requestId)
                        .header("X-API-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.script", containsString("end;")))
                .andExpect(jsonPath("$.data.model").value("deepseek-chat"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        JsonNode json = objectMapper.readTree(response);
        String script = json.path("data").path("script").asText();
        assertThat(script).contains("诺艾尔:前辈，欢迎来到测试。");
        assertThat(script).contains("setVar:score=0;");
        assertThat(script).endsWith("end;");

        Path startFile = GAME_ROOT.resolve("scene/start.txt");
        assertThat(startFile).exists();
        assertThat(Files.readString(startFile)).isEqualTo(script);

        mockMvc.perform(get("/api/galgame/script").header("X-API-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", containsString("end;")));

        mockMvc.perform(get("/api/galgame/script/raw"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string(containsString("end;")));

        mockMvc.perform(get("/api/galgame/history").header("X-API-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].paperTitle").value("测试论文"));

        mockMvc.perform(get("/api/galgame/progress/" + requestId).header("X-API-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stage").value("done"))
                .andExpect(jsonPath("$.data.percent").value(100))
                .andExpect(jsonPath("$.data.done").value(true))
                .andExpect(jsonPath("$.data.failed").value(false));
    }

    @Test
    void asyncGenerationCreatesJobAndCompletes() throws Exception {
        MockMultipartFile file = paperFile();
        String accepted = mockMvc.perform(multipart("/api/galgame/generate/async")
                        .file(file)
                        .param("characterPrompt", "角色名称: 诺艾尔\n角色定位: 女仆\n说话风格: 温和")
                        .param("figureFile", "stand.png")
                        .param("questionCount", "6")
                        .header("X-API-Key", API_KEY))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        String jobId = objectMapper.readTree(accepted).path("data").path("jobId").asText();
        String statusJson = null;
        for (int attempt = 0; attempt < 100; attempt++) {
            statusJson = mockMvc.perform(get("/api/galgame/jobs/" + jobId).header("X-API-Key", API_KEY))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString(StandardCharsets.UTF_8);
            String status = objectMapper.readTree(statusJson).path("data").path("status").asText();
            if ("SUCCEEDED".equals(status) || "FAILED".equals(status)) {
                break;
            }
            Thread.sleep(100L);
        }

        JsonNode data = objectMapper.readTree(statusJson).path("data");
        assertThat(data.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(data.path("result").path("paperTitle").asText()).isEqualTo("测试论文");
        assertThat(data.path("result").path("script").asText()).contains("end;");
    }

    @Test
    void progressRequiresApiKeyAndRejectsUnknownRequest() throws Exception {
        mockMvc.perform(get("/api/galgame/progress/missing"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/galgame/progress/missing").header("X-API-Key", API_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("生成任务不存在或已过期"));
    }

    @Test
    void rejectsQuestionCountOutsideRange() throws Exception {
        mockMvc.perform(multipart("/api/galgame/generate")
                        .file(paperFile())
                        .param("questionCount", "2")
                        .header("X-API-Key", API_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("3–8")));
    }

    @Test
    void rejectsFigureOutsideManifest() throws Exception {
        MockMultipartFile file = paperFile();

        mockMvc.perform(multipart("/api/galgame/generate")
                        .file(file)
                        .param("figureFile", "../secret.png")
                        .header("X-API-Key", API_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("立绘")));
    }

    private MockMultipartFile paperFile() {
        String content = """
                测试论文
                摘要：这是测试摘要。
                关键词：Spring AI
                引言：这是测试正文。
                """;
        return new MockMultipartFile(
                "file", "paper.txt", MediaType.TEXT_PLAIN_VALUE,
                content.getBytes(StandardCharsets.UTF_8));
    }
}
