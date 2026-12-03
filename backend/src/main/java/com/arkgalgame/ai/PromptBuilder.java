package com.arkgalgame.ai;

import com.arkgalgame.common.AiGenerationException;
import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.paper.PaperDocument;
import com.arkgalgame.webgal.AssetManifest;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class PromptBuilder {

    public static final String CHARACTER_SYSTEM_PROMPT =
            "你是专业的GAL游戏角色设定师，擅长优化角色提示词格式和内容。";
    public static final String SCRIPT_SYSTEM_PROMPT =
            "你是专业的WebGAL视觉小说脚本创作者，精通WebGAL脚本语法（对话/选择/变量/条件跳转/立绘/背景/BGM/动画/特效），"
                    + "能生成演出丰富、对话自然、知识点讲解详细的完整视觉小说学习游戏脚本。";

    public static final int MIN_QUESTION_COUNT = 3;
    public static final int MAX_QUESTION_COUNT = 8;
    public static final int POINTS_PER_QUESTION = 20;

    public String buildCharacterNormalizationPrompt(String rawPrompt) {
        return """
                请将以下原始角色提示词加工为指定格式，要求：
                1. 严格按照以下格式输出，仅输出加工后的内容，无多余字符：
                角色名称: [名称]
                角色定位: [详细定位，包含年龄、身份、性格、核心目标]
                说话风格: [详细风格描述，包含称呼、语速、语气、句式、语气词等]
                常用语气词: [列举常用语气词，用、分隔]
                2. 加工后的内容要贴合人设，语言流畅，符合GAL游戏角色设定风格；
                3. 保留原始提示词的核心信息，优化表述，补充合理的细节（如年龄、身份背景）。

                原始提示词：
                %s
                """.formatted(clean(rawPrompt));
    }

    public CharacterProfile parseCharacterProfile(String formattedPrompt) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String rawLine : clean(formattedPrompt).lines().toList()) {
            String line = rawLine.strip();
            if (line.startsWith("-") || line.startsWith("*")) {
                line = line.substring(1).strip();
            }
            int separator = line.indexOf(':');
            int chineseSeparator = line.indexOf('：');
            if (chineseSeparator >= 0 && (separator < 0 || chineseSeparator < separator)) {
                separator = chineseSeparator;
            }
            if (separator <= 0) {
                continue;
            }
            String key = line.substring(0, separator).strip();
            String value = line.substring(separator + 1).strip();
            if (!key.isBlank() && !value.isBlank()) {
                fields.put(key, value);
            }
        }
        String name = fields.get("角色名称");
        String positioning = fields.get("角色定位");
        String speakingStyle = fields.get("说话风格");
        if (name == null || positioning == null || speakingStyle == null) {
            throw new AiGenerationException("AI 生成的角色设定缺少必要字段（角色名称/角色定位/说话风格）");
        }
        return new CharacterProfile(name, positioning, speakingStyle, fields.getOrDefault("常用语气词", ""));
    }

    /**
     * Resolve the number of quiz questions. When the caller does not specify a
     * count, longer papers get more questions so the game scales with the
     * source material instead of always asking exactly five questions.
     */
    public QuestionPlan questionPlan(PaperDocument paper, Integer requestedQuestionCount) {
        int questionCount = requestedQuestionCount != null
                ? requestedQuestionCount
                : autoQuestionCount(paper == null ? 0 : paper.characterCount());
        if (questionCount < MIN_QUESTION_COUNT || questionCount > MAX_QUESTION_COUNT) {
            throw new BadRequestException(
                    "题目数量需在 " + MIN_QUESTION_COUNT + "–" + MAX_QUESTION_COUNT + " 道之间");
        }
        int goodEndingThreshold = (int) Math.ceil(questionCount * 0.6) * POINTS_PER_QUESTION;
        return new QuestionPlan(questionCount, POINTS_PER_QUESTION, goodEndingThreshold);
    }

    /**
     * 3 questions for short documents, then one more per 1500 characters,
     * capped at 8. This is intentionally content-length based rather than a
     * fixed template.
     */
    public int autoQuestionCount(int characterCount) {
        if (characterCount < 1500) {
            return MIN_QUESTION_COUNT;
        }
        int buckets = 1 + (characterCount - 1500) / 1500;
        return Math.min(MAX_QUESTION_COUNT, MIN_QUESTION_COUNT + buckets);
    }

    public record QuestionPlan(int questionCount, int pointsPerQuestion, int goodEndingThreshold) {
    }

    public String buildScriptPrompt(PaperDocument paper, CharacterProfile character,
                                    String figureFile, AssetManifest manifest) {
        return buildScriptPrompt(paper, character, figureFile, manifest, null);
    }

    public String buildScriptPrompt(PaperDocument paper, CharacterProfile character,
                                    String figureFile, AssetManifest manifest,
                                    Integer requestedQuestionCount) {
        QuestionPlan plan = questionPlan(paper, requestedQuestionCount);
        String backgrounds = String.join("、", manifest.backgrounds());
        String bgm = String.join("、", manifest.bgm());
        String effects = String.join("、", manifest.effects());
        String figures = String.join("、", manifest.figures());

        String bgHint = "";
        if (manifest.backgrounds().stream().anyMatch(bg -> bg.contains("bg_classroom") || bg.contains("bg_bedroom"))) {
            bgHint = """
                    背景主题适配（根据论文内容选择最合适的背景）：
                    - 教学类/学术类内容 → bg_classroom.png（教室）
                    - 生活类/轻松内容 → bg_bedroom.png 或 bg_livingroom.png（卧室/客厅）
                    - 旅行/地理/户外内容 → bg_road.png（公路）
                    - 其他 → bg.png（默认）
                    """;
        }

        String figureSection;
        if (figureFile != null && !figureFile.isBlank()) {
            figureSection = """
                    【可用演出资源（必须使用）】
                    - 主角立绘: %s （用 changeFigure:%s 显示，这是玩家选定的角色）
                    - 其他立绘: %s （备用，一般不用）
                    - 背景图: %s （用 changeBg:文件名 显示）
                    %s
                    - 背景音乐: %s （用 bgm:文件名 -volume=60 -enter=3000; 播放）
                    - 天气特效: pixiInit; 后可用 pixiPerform:特效名; （可选：%s）
                    - 立绘动画: setAnimation:enter-from-left/enter-from-right/shake -target=fig-center -next;
                    """.formatted(figureFile, figureFile, figures, backgrounds, bgHint, bgm, effects);
        } else {
            figureSection = """
                    【可用演出资源（必须使用，无立绘模式）】
                    - 背景图: %s （用 changeBg:文件名 显示）
                    %s
                    - 背景音乐: %s （用 bgm:文件名 -volume=60 -enter=3000; 播放）
                    - 天气特效: pixiInit; 后可用 pixiPerform:特效名; （可选：%s）
                    """.formatted(backgrounds, bgHint, bgm, effects);
        }

        String characterDescription = """
                角色1:
                - 名称: %s
                - 定位: %s
                - 说话风格: %s
                要求：对话符合角色人设，自然流畅，称呼玩家为“前辈”。
                """.formatted(character.name(), character.positioning(), character.speakingStyle());

        String paperContent = truncate(clean(paper.content()), 6000);

        StringBuilder prompt = new StringBuilder();
        prompt.append("你是WebGAL视觉小说脚本创作者。请根据论文内容生成一个完整的视觉小说学习游戏脚本。\n\n");
        prompt.append(figureSection).append("\n");
        prompt.append("""
                【WebGAL脚本语法（必须严格遵守）】
                - 对话: 角色名:台词; （英文冒号+英文分号）
                - 旁白: :台词; （冒号前留空）
                - 黑屏独白: intro:第一行|第二行|第三行 -hold; （|是换行）
                - 选择题: choose:选项1:A1|选项2:B1|选项3:C1; （仅3个选项）
                - 标签: label:A1; / label:end1; （数字与题号对应）
                - 跳转: jumpLabel:end1;
                - 设置变量: setVar:score=0; / setVar:score=score+__POINTS__;
                - 用户输入: getUserInput:name -title=请问怎么称呼您 -buttonText=确认;
                - 变量插值: {name} 在台词中显示玩家名字
                - 条件跳转: jumpLabel:good_end -when=score>=__THRESHOLD__;
                - 结束: end;

                【脚本结构（严格按此顺序）】

                第一部分-开场演出：
                intro:论文主题相关的引入文字|两到三行|营造氛围 -hold;
                bgm:s_Title.mp3 -volume=60 -enter=3000;
                changeBg:bg.png -next;
                """.replace("__POINTS__", String.valueOf(plan.pointsPerQuestion()))
                .replace("__THRESHOLD__", String.valueOf(plan.goodEndingThreshold())));
        if (figureFile != null && !figureFile.isBlank()) {
            prompt.append("setAnimation:enter-from-right -target=fig-center -next;\n");
            prompt.append("changeFigure:").append(figureFile).append(" -next;\n");
        }
        prompt.append("""
                角色名:开场问候（用{name}称呼玩家）;

                第二部分-询问姓名：
                getUserInput:name -title=请问怎么称呼您 -buttonText=确认;
                角色名:很高兴认识您，{name}！今天我们一起学习《论文主题》;

                第三部分-初始化计分：
                setVar:score=0;

                第四部分-共 __QUESTION_COUNT__ 道问答题（N从1到__QUESTION_COUNT__）：
                题目数量：共 __QUESTION_COUNT__ 道，不要多也不要少；根据论文内容覆盖核心知识点，难度递进。
                角色名:自然引出题目（1-2句，贴合角色人设）;
                choose:选项A文本:A{N}|选项B文本:B{N}|选项C文本:C{N};
                label:A{N};
                角色名:回应（若错误：解释原因+正确原理，2-3句）;
                jumpLabel:end{N};
                label:B{N};
                角色名:回应（若正确：setVar:score=score+__POINTS__; 然后夸奖+讲解，2-3句）;
                jumpLabel:end{N};
                label:C{N};
                角色名:回应（若错误：解释原因+正确原理，2-3句）;
                jumpLabel:end{N};
                label:end{N};
                角色名:明确正确答案+核心讲解（2-3句，含实际应用例子）;
                （N 为题号，取 1..__QUESTION_COUNT__：第 1 题用 A1/B1/C1/end1，第 2 题用 A2/B2/C2/end2，依此类推；禁止所有题目复用同一组标签）
                （除最后一题外：角色名:自然过渡到下一题;）

                最后部分-结局分支（根据分数）：
                角色名:学习结束的总结（1-2句）;
                jumpLabel:good_end -when=score>=__THRESHOLD__;
                jumpLabel:bad_end;

                label:good_end;
                角色名:高分结局：真诚夸奖{name}的表现（3句，有温度的总结）;
                jumpLabel:final;

                label:bad_end;
                角色名:低分结局：温柔鼓励{name}不要气馁，强调学到的知识（3句）;
                jumpLabel:final;

                label:final;
                角色名:告别语（1-2句）;
                end;

                【内容要求】
                1. 台词符合角色人设，自然日常，不机械罗列知识点
                2. 每句台词20字以内，超长自然拆分
                3. 知识点讲解详细有层次：错误原因+正确原理+实际例子
                4. 在合适位置插入演出：如讲到环境相关内容时用天气特效、答对时立绘shake动画
                5. 只输出脚本内容，无任何解释、标题、代码块标记

                【论文内容】
                论文标题："""
                .replace("__QUESTION_COUNT__", String.valueOf(plan.questionCount()))
                .replace("__POINTS__", String.valueOf(plan.pointsPerQuestion()))
                .replace("__THRESHOLD__", String.valueOf(plan.goodEndingThreshold())))
                .append(clean(paper.title())).append('\n');
        prompt.append("论文摘要：").append(clean(paper.abstractText())).append('\n');
        prompt.append("论文内容：").append(paperContent).append('\n');
        prompt.append("\n【角色设定】\n").append(characterDescription);
        return clean(prompt.toString());
    }

    private String truncate(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        if (text.codePointCount(0, text.length()) <= maxCodePoints) {
            return text;
        }
        int endIndex = text.offsetByCodePoints(0, maxCodePoints);
        return text.substring(0, endIndex) + "\n...(内容过长已截断)";
    }

    private String clean(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(text.length());
        text.codePoints()
                .filter(codePoint -> !(codePoint >= 0xD800 && codePoint <= 0xDFFF))
                .forEach(builder::appendCodePoint);
        return builder.toString().replace("\r\n", "\n").replace('\r', '\n').strip();
    }

    public record CharacterProfile(String name, String positioning, String speakingStyle, String toneWords) {
        public List<String> toneWordList() {
            return toneWords == null || toneWords.isBlank()
                    ? List.of()
                    : List.of(toneWords.split("、"));
        }
    }
}
