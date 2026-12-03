package com.arkgalgame.paper;

import com.arkgalgame.common.BadRequestException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class PaperParseService {

    private static final long MAX_FILE_SIZE = 20L * 1024 * 1024;
    private static final Set<String> SUPPORTED_FORMATS = Set.of("pdf", "docx", "txt");

    public PaperDocument parse(MultipartFile file) {
        validate(file);
        try {
            return parse(new PaperUpload(file.getBytes(), file.getOriginalFilename(), file.getSize()));
        } catch (IOException exception) {
            throw new BadRequestException("读取论文文件失败：" + exception.getMessage());
        }
    }

    public PaperDocument parse(PaperUpload upload) {
        validate(upload);
        String originalName = upload.fileName() == null ? "paper" : upload.fileName();
        String sourceName = java.nio.file.Path.of(originalName).getFileName().toString();
        String format = extensionOf(sourceName);

        String text;
        String title;
        int pageCount;
        try {
            switch (format) {
                case "pdf" -> {
                    PdfText pdfText = parsePdf(upload.content());
                    text = pdfText.text();
                    title = firstNonBlankLine(text);
                    pageCount = pdfText.pageCount();
                }
                case "docx" -> {
                    DocxText docxText = parseDocx(upload.content());
                    text = docxText.text();
                    title = docxText.title() == null || docxText.title().isBlank()
                            ? firstNonBlankLine(text)
                            : docxText.title().trim();
                    pageCount = docxText.paragraphCount();
                }
                default -> {
                    text = parseTxt(upload.content());
                    title = firstNonBlankLine(text);
                    pageCount = Math.max(1, countLines(text) / 40);
                }
            }
        } catch (IOException exception) {
            throw new BadRequestException("解析论文失败：" + exception.getMessage());
        }

        text = cleanText(text);
        if (text.isBlank()) {
            throw new BadRequestException("论文内容为空或无法提取文本");
        }
        String abstractText = extractAbstract(text);
        return new PaperDocument(
                sourceName,
                format,
                cleanLine(title),
                abstractText,
                text,
                Math.max(1, pageCount),
                text.length());
    }

    public void validate(PaperUpload upload) {
        if (upload == null || upload.content().length == 0) {
            throw new BadRequestException("请上传论文文件");
        }
        validateSizeAndName(upload.size(), upload.fileName());
    }

    private void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("请上传论文文件");
        }
        validateSizeAndName(file.getSize(), file.getOriginalFilename());
    }

    private void validateSizeAndName(long size, String name) {
        if (size > MAX_FILE_SIZE) {
            throw new BadRequestException("论文文件不能超过 20MB");
        }
        if (name == null || !SUPPORTED_FORMATS.contains(extensionOf(name))) {
            throw new BadRequestException("仅支持 PDF、DOCX、TXT 格式");
        }
    }

    private PdfText parsePdf(byte[] bytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            String text = new PDFTextStripper().getText(document);
            return new PdfText(text, document.getNumberOfPages());
        }
    }

    private DocxText parseDocx(byte[] bytes) throws IOException {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            List<XWPFParagraph> paragraphs = document.getParagraphs();
            String text = paragraphs.stream()
                    .map(XWPFParagraph::getText)
                    .filter(paragraph -> !paragraph.isBlank())
                    .reduce((left, right) -> left + "\n" + right)
                    .orElse("");
            String title = document.getProperties().getCoreProperties().getTitle();
            return new DocxText(text, title, Math.max(1, paragraphs.size() / 20));
        }
    }

    private String parseTxt(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        return text;
    }

    String extractAbstract(String text) {
        if (text == null || text.isBlank()) {
            return "未找到摘要";
        }
        for (String keyword : List.of("摘要", "Abstract", "ABSTRACT")) {
            int start = text.indexOf(keyword);
            if (start < 0) {
                continue;
            }
            int contentStart = start + keyword.length();
            int end = text.length();
            for (String endKeyword : List.of("引言", "Introduction", "INTRODUCTION", "关键词", "Keywords")) {
                int candidate = text.indexOf(endKeyword, contentStart);
                if (candidate >= 0) {
                    end = Math.min(end, candidate);
                }
            }
            String result = text.substring(contentStart, end).trim();
            if (!result.isBlank()) {
                return result.length() > 500 ? result.substring(0, 500) : result;
            }
        }
        return "未找到摘要";
    }

    private String firstNonBlankLine(String text) {
        if (text == null) {
            return "未知标题";
        }
        return text.lines()
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .findFirst()
                .orElse("未知标题");
    }

    private int countLines(String text) {
        return (int) text.lines().count();
    }

    private String cleanText(String text) {
        StringBuilder builder = new StringBuilder(text.length());
        text.codePoints()
                .filter(codePoint -> !(codePoint >= 0xD800 && codePoint <= 0xDFFF))
                .forEach(builder::appendCodePoint);
        return builder.toString().replace("\r\n", "\n").replace('\r', '\n');
    }

    private String cleanLine(String text) {
        return text == null ? "" : text.strip();
    }

    private String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private record PdfText(String text, int pageCount) {
    }

    private record DocxText(String text, String title, int paragraphCount) {
    }
}
