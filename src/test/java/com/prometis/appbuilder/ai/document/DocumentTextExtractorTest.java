package com.prometis.appbuilder.ai.document;

import com.prometis.appbuilder.ai.AiException;
import com.prometis.appbuilder.ai.AiProperties;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DocumentTextExtractorTest {
    private final DocumentTextExtractor extractor = extractor(null);

    private static DocumentTextExtractor extractor(Integer maxLength) {
        return new DocumentTextExtractor(new AiProperties(null, null, null, null, null, null, null, null, null, null, null, null, null, null, maxLength));
    }

    private interface Writer {
        void write(ByteArrayOutputStream out) throws IOException;
    }

    private static byte[] bytes(Writer writer) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writer.write(out);
        return out.toByteArray();
    }

    private static byte[] pdf(String password, String... pages) throws IOException {
        try(PDDocument document = new PDDocument()) {
            for(String text : pages) {
                PDPage page = new PDPage();
                document.addPage(page);
                if(!text.isEmpty()) {
                    try(PDPageContentStream content = new PDPageContentStream(document, page)) {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        content.newLineAtOffset(50, 700);
                        content.showText(text);
                        content.endText();
                    }
                }
            }
            if(password != null) {
                document.protect(new StandardProtectionPolicy(password, password, new AccessPermission()));
            }
            return bytes(document::save);
        }
    }

    @Test
    void pdf_는_쪽마다_나누고_글자가_없는_쪽을_알린다() throws Exception {
        var result = extractor.extract("기획서.PDF", pdf(null, "Leave request", "", "Approval list"));
        assertTrue(result.text().contains("## 1쪽: Leave request\nLeave request"), result.text());
        assertTrue(result.text().contains("## 3쪽: Approval list"));
        assertEquals("2쪽은 글자가 없어 읽지 못했습니다.", result.notice());
    }

    @Test
    void docx_는_제목과_표를_순서대로_읽는다() throws Exception {
        byte[] file;
        try(XWPFDocument document = new XWPFDocument()) {
            CTStyle style = CTStyle.Factory.newInstance();
            style.setStyleId("1");
            style.addNewName().setVal("heading 1");
            document.createStyles().addStyle(new XWPFStyle(style));
            XWPFParagraph title = document.createParagraph();
            title.setStyle("1");
            title.createRun().setText("휴가 신청 화면");
            document.createParagraph().createRun().setText("사원이 휴가를 신청한다.");
            XWPFTable table = document.createTable(2, 2);
            table.getRow(0).getCell(0).setText("항목");
            table.getRow(0).getCell(1).setText("필수");
            table.getRow(1).getCell(0).setText("시작일");
            table.getRow(1).getCell(1).setText("Y");
            document.createParagraph().createRun().setText("끝");
            file = bytes(document::write);
        }
        var result = extractor.extract("a.docx", file);
        assertEquals("# 휴가 신청 화면\n사원이 휴가를 신청한다.\n| 항목 | 필수 |\n| 시작일 | Y |\n\n끝", result.text());
        assertNull(result.notice());
    }

    @Test
    void xlsx_는_시트마다_읽고_빈_칸의_자리를_지킨다() throws Exception {
        byte[] file;
        try(XSSFWorkbook workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("화면 목록");
            var row = sheet.createRow(0);
            row.createCell(0).setCellValue("사원 관리");
            row.createCell(2).setCellValue(3);
            workbook.createSheet("테이블").createRow(4).createCell(0).setCellValue("emp");
            file = bytes(workbook::write);
        }
        String text = extractor.extract("a.xlsx", file).text();
        assertTrue(text.contains("## 시트: 화면 목록\n| 사원 관리 |  | 3 |"), text);
        assertTrue(text.contains("## 시트: 테이블\n| emp |"), text);
    }

    @Test
    void pptx_는_슬라이드의_글과_표를_읽고_그림은_알린다() throws Exception {
        byte[] file;
        try(XMLSlideShow show = new XMLSlideShow()) {
            XSLFSlide slide = show.createSlide();
            slide.createTextBox().setText("승인 버튼을 누르면 상태가 바뀐다");
            XSLFTable table = slide.createTable(1, 2);
            table.getCell(0, 0).setText("상태");
            table.getCell(0, 1).setText("승인");
            show.addPicture(new byte[]{1, 2, 3}, org.apache.poi.sl.usermodel.PictureData.PictureType.PNG);
            file = bytes(show::write);
        }
        var result = extractor.extract("a.pptx", file);
        assertTrue(result.text().contains("## 슬라이드 1\n승인 버튼을 누르면 상태가 바뀐다\n| 상태 | 승인 |"), result.text());
        assertEquals("그림 1개는 읽지 못했습니다.", result.notice());
    }

    @Test
    void 글_파일은_UTF8_과_예전_한글을_읽는다() {
        assertEquals("# 제목\n내용", extractor.extract("a.md", "\uFEFF# 제목\r\n내용\r\n".getBytes(StandardCharsets.UTF_8)).text());
        assertEquals("한글 기획서", extractor.extract("a.txt", "한글 기획서".getBytes(Charset.forName("MS949"))).text());
    }

    @Test
    void 긴_문서는_앞부분만_읽고_알린다() {
        var result = extractor(1000).extract("a.txt", "가나다라마\n".repeat(500).getBytes(StandardCharsets.UTF_8));
        assertTrue(result.text().length() <= 1000);
        assertTrue(result.notice().contains("1,000자"));
    }

    @Test
    void 읽을_수_없는_파일은_이유를_알린다() throws Exception {
        assertMessage("PDF 로 저장", "a.hwp", new byte[]{1});
        assertMessage("docx 로 저장", "a.doc", new byte[]{1});
        assertMessage("읽을 수 없는 파일 형식", "a.exe", new byte[]{1});
        assertMessage("읽을 수 없는 파일 형식", "파일", new byte[]{1});
        assertMessage("글자를 찾지 못했습니다", "a.pdf", pdf(null, "", ""));
        assertMessage("글자를 찾지 못했습니다", "a.txt", " \n ".getBytes(StandardCharsets.UTF_8));
        assertMessage("암호", "a.pdf", pdf("secret", "x"));
        for(String extension : new String[]{"pdf", "docx", "xlsx", "pptx"}) {
            assertMessage("문서를 읽지 못했습니다", "a." + extension, "그냥 글".getBytes(StandardCharsets.UTF_8));
        }
    }

    private void assertMessage(String expected, String fileName, byte[] bytes) {
        AiException e = assertThrows(AiException.class, () -> extractor.extract(fileName, bytes), fileName);
        assertEquals(400, e.getStatus());
        assertTrue(e.getMessage().contains(expected), fileName + ": " + e.getMessage());
    }
}
