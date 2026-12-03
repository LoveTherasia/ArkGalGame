package com.arkgalgame.paper;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class PaperParseServiceTest {

    private final PaperParseService service = new PaperParseService();

    @Test
    void parsesTxtWithChineseAbstract() {
        String content = """
                基于大模型的论文视觉小说生成
                摘要：本文提出一种将论文自动改编为视觉小说的方法。
                关键词：大模型；视觉小说；WebGAL
                引言：论文正文从这里开始。
                """;
        MockMultipartFile file = new MockMultipartFile(
                "file", "paper.txt", "text/plain", content.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        PaperDocument document = service.parse(file);

        assertThat(document.title()).isEqualTo("基于大模型的论文视觉小说生成");
        assertThat(document.abstractText()).contains("本文提出一种将论文自动改编为视觉小说的方法");
        assertThat(document.format()).isEqualTo("txt");
        assertThat(document.pageCount()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void parsesDocx() throws Exception {
        byte[] bytes;
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.createParagraph().createRun().setText("测试论文标题");
            document.createParagraph().createRun().setText("摘要：这是 DOCX 摘要。");
            document.createParagraph().createRun().setText("关键词：测试");
            document.createParagraph().createRun().setText("引言：正文内容。");
            document.write(output);
            bytes = output.toByteArray();
        }
        MockMultipartFile file = new MockMultipartFile(
                "file", "paper.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", bytes);

        PaperDocument parsed = service.parse(file);

        assertThat(parsed.title()).isEqualTo("测试论文标题");
        assertThat(parsed.abstractText()).contains("这是 DOCX 摘要");
        assertThat(parsed.format()).isEqualTo("docx");
    }

    @Test
    void parsesPdf() throws Exception {
        byte[] bytes;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 700);
                content.showText("A Test Paper");
                content.newLineAtOffset(0, -20);
                content.showText("Abstract");
                content.newLineAtOffset(0, -20);
                content.showText("This is a test abstract.");
                content.newLineAtOffset(0, -20);
                content.showText("Introduction");
                content.newLineAtOffset(0, -20);
                content.showText("Body text.");
                content.endText();
            }
            document.save(output);
            bytes = output.toByteArray();
        }
        MockMultipartFile file = new MockMultipartFile("file", "paper.pdf", "application/pdf", bytes);

        PaperDocument parsed = service.parse(file);

        assertThat(parsed.title()).isEqualTo("A Test Paper");
        assertThat(parsed.abstractText()).contains("This is a test abstract");
        assertThat(parsed.format()).isEqualTo("pdf");
        assertThat(parsed.pageCount()).isEqualTo(1);
    }
}
