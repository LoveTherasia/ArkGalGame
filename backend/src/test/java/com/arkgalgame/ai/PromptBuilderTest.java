package com.arkgalgame.ai;

import com.arkgalgame.paper.PaperDocument;
import com.arkgalgame.webgal.AssetManifest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PromptBuilderTest {

    private final PromptBuilder builder = new PromptBuilder();

    @Test
    void parsesChineseAndAsciiSeparators() {
        String formatted = """
                - 角色名称：诺艾尔
                角色定位: 西风骑士团女仆
                说话风格：温和恭敬
                常用语气词：好的、请交给我吧
                """;

        PromptBuilder.CharacterProfile profile = builder.parseCharacterProfile(formatted);

        assertThat(profile.name()).isEqualTo("诺艾尔");
        assertThat(profile.positioning()).isEqualTo("西风骑士团女仆");
        assertThat(profile.speakingStyle()).isEqualTo("温和恭敬");
        assertThat(profile.toneWordList()).containsExactly("好的", "请交给我吧");
    }

    @Test
    void buildsScriptPromptWithPaperCharactersAndAssets() {
        PaperDocument paper = new PaperDocument(
                "paper.txt", "txt", "测试论文", "这是摘要", "这是正文", 1, 4);
        PromptBuilder.CharacterProfile character =
                new PromptBuilder.CharacterProfile("诺艾尔", "女仆", "温和", "好的");
        AssetManifest manifest = new AssetManifest(
                List.of("stand.png"),
                List.of("bg_classroom.png", "bg.png"),
                List.of("s_Title.mp3"),
                List.of("rain"));

        String prompt = builder.buildScriptPrompt(paper, character, "stand.png", manifest);

        assertThat(prompt)
                .contains("测试论文")
                .contains("这是摘要")
                .contains("诺艾尔")
                .contains("stand.png")
                .contains("bg_classroom.png")
                .contains("【WebGAL脚本语法")
                .contains("getUserInput:name")
                .contains("共 3 道问答题")
                .contains("jumpLabel:good_end -when=score>=40");
    }

    @Test
    void questionPlanAdaptsToPaperLengthAndOverride() {
        assertThat(builder.questionPlan(paper(800), null).questionCount()).isEqualTo(3);
        assertThat(builder.questionPlan(paper(800), null).goodEndingThreshold()).isEqualTo(40);

        assertThat(builder.questionPlan(paper(3000), null).questionCount()).isEqualTo(5);
        assertThat(builder.questionPlan(paper(3000), null).goodEndingThreshold()).isEqualTo(60);

        assertThat(builder.questionPlan(paper(9000), null).questionCount()).isEqualTo(8);
        assertThat(builder.questionPlan(paper(9000), 4).questionCount()).isEqualTo(4);
        assertThat(builder.questionPlan(paper(9000), 4).goodEndingThreshold()).isEqualTo(60);
        assertThat(builder.questionPlan(paper(6000), 6).questionCount()).isEqualTo(6);
        assertThat(builder.questionPlan(paper(6000), 6).goodEndingThreshold()).isEqualTo(80);
    }

    private PaperDocument paper(int characterCount) {
        return new PaperDocument("paper.txt", "txt", "测试论文", "摘要", "正文", 1, characterCount);
    }
}
