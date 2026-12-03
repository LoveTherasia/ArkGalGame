package com.arkgalgame.ai;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class ScriptValidator {

    private static final Pattern JUMP_END_PATTERN = Pattern.compile("(jumpLabel:end\\d+);.*");
    private static final Pattern CHOOSE_D_PATTERN = Pattern.compile(":D\\d+;");
    private static final Pattern MULTI_SEMICOLON_PATTERN = Pattern.compile(";+");
    private static final Pattern SCORE_INCREMENT_PATTERN = Pattern.compile("^setVar:score=score\\+(\\d+);$");
    private static final Pattern GOOD_END_PATTERN = Pattern.compile("^jumpLabel:good_end\\s+-when=score>=(\\d+);$");
    private static final List<String> STRUCTURE_PREFIXES = List.of(
            "intro", "bgm", "changeBg", "changeFigure", "setAnimation", "pixi",
            "getUserInput", "setVar", "choose", "label", "jumpLabel", "end");

    public String validateAndFix(String rawScript) {
        if (rawScript == null || rawScript.isBlank()) {
            return "setVar:score=0;\nend;";
        }
        String text = rawScript
                .replaceAll("(?m)^\\s*```[^\\n]*\\n?", "")
                .replace("```", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n');
        List<String> result = new ArrayList<>();
        for (String rawLine : text.split("\n")) {
            String line = clean(rawLine).strip();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("jumpLabel:")) {
                Matcher matcher = JUMP_END_PATTERN.matcher(line);
                if (matcher.matches()) {
                    line = matcher.group(1) + ";";
                }
                line = collapseSemicolons(line);
                append(result, line);
                continue;
            }
            if (line.startsWith("choose:")) {
                String[] options = line.split("\\|");
                if (options.length > 3) {
                    line = String.join("|", options[0], options[1], options[2]);
                }
                line = CHOOSE_D_PATTERN.matcher(line).replaceAll(";");
                if (!line.endsWith(";")) {
                    line = line + ";";
                }
                append(result, line);
                continue;
            }
            if (line.endsWith(";")) {
                line = collapseSemicolons(line);
            } else {
                line = line + ";";
            }
            append(result, line);
        }
        alignGoodEndingThreshold(result);
        return ensureEssentialStructure(result);
    }

    private void alignGoodEndingThreshold(List<String> lines) {
        int questionCount = 0;
        int pointsPerQuestion = PromptBuilder.POINTS_PER_QUESTION;
        boolean pointsFound = false;
        for (String line : lines) {
            if (line.startsWith("choose:")) {
                questionCount++;
            }
            Matcher matcher = SCORE_INCREMENT_PATTERN.matcher(line);
            if (!pointsFound && matcher.matches()) {
                pointsPerQuestion = Integer.parseInt(matcher.group(1));
                pointsFound = true;
            }
        }
        if (questionCount == 0 || !pointsFound) {
            return;
        }
        int threshold = (int) Math.ceil(questionCount * 0.6) * pointsPerQuestion;
        for (int i = 0; i < lines.size(); i++) {
            if (GOOD_END_PATTERN.matcher(lines.get(i)).matches()) {
                lines.set(i, "jumpLabel:good_end -when=score>=" + threshold + ";");
            }
        }
    }

    private String ensureEssentialStructure(List<String> lines) {
        if (lines.isEmpty()) {
            return "setVar:score=0;\nend;";
        }
        boolean hasScore = lines.stream().anyMatch(line -> line.startsWith("setVar:score"));
        if (!hasScore) {
            int insertAt = -1;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.contains(":") && STRUCTURE_PREFIXES.stream().noneMatch(line::startsWith)) {
                    insertAt = i;
                    break;
                }
            }
            if (insertAt >= 0) {
                lines.add(insertAt, "setVar:score=0;");
            } else {
                lines.add("setVar:score=0;");
            }
        }
        String last = lines.get(lines.size() - 1);
        if (!last.startsWith("end")) {
            lines.add("end;");
        }
        return String.join("\n", lines);
    }

    private void append(List<String> lines, String line) {
        if (lines.isEmpty() || !lines.get(lines.size() - 1).equals(line)) {
            lines.add(line);
        }
    }

    private String collapseSemicolons(String line) {
        return MULTI_SEMICOLON_PATTERN.matcher(line).replaceAll(";");
    }

    private String clean(String text) {
        StringBuilder builder = new StringBuilder(text.length());
        text.codePoints()
                .filter(codePoint -> !(codePoint >= 0xD800 && codePoint <= 0xDFFF))
                .forEach(builder::appendCodePoint);
        return builder.toString();
    }
}
