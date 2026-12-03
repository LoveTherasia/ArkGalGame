package com.arkgalgame.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScriptValidatorTest {

    private final ScriptValidator validator = new ScriptValidator();

    @Test
    void fixesCommonFormatIssuesAndAddsMissingStructure() {
        String raw = """
                ```webgal
                角色:你好
                choose:选项A:A1|选项B:B1|选项C:C1|选项D:D1
                jumpLabel:end1; 多余内容
                ```
                """;

        String script = validator.validateAndFix(raw);

        assertThat(script).startsWith("setVar:score=0;");
        assertThat(script).contains("角色:你好;");
        assertThat(script).contains("choose:选项A:A1|选项B:B1|选项C:C1;");
        assertThat(script).doesNotContain("选项D");
        assertThat(script).contains("jumpLabel:end1;");
        assertThat(script).endsWith("end;");
    }

    @Test
    void keepsExistingScoreAndDoesNotDuplicateEnd() {
        String script = validator.validateAndFix("setVar:score=0;\n角色:你好;\nend;");

        assertThat(script.lines().filter(line -> line.startsWith("setVar:score")).count()).isEqualTo(1);
        assertThat(script.lines().filter(line -> line.equals("end;")).count()).isEqualTo(1);
    }

    @Test
    void preservesNonConsecutiveRepeatedDialogue() {
        String script = validator.validateAndFix("角色:……;\n角色:好的;\n角色:……;\nend;");

        assertThat(script.lines().filter(line -> line.equals("角色:……;")).count()).isEqualTo(2);
    }

    @Test
    void alignsGoodEndingThresholdWithQuestionCount() {
        String raw = """
                choose:1:A1|2:B1|3:C1;
                choose:1:A2|2:B2|3:C2;
                choose:1:A3|2:B3|3:C3;
                setVar:score=score+20;
                jumpLabel:good_end -when=score>=60;
                end;
                """;

        String script = validator.validateAndFix(raw);

        assertThat(script).contains("jumpLabel:good_end -when=score>=40;");
    }

    @Test
    void handlesBlankInput() {
        assertThat(validator.validateAndFix("")).isEqualTo("setVar:score=0;\nend;");
    }
}
