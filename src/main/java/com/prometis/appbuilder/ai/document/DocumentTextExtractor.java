package com.prometis.appbuilder.ai.document;

import com.prometis.appbuilder.ai.AiException;
import com.prometis.appbuilder.ai.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xslf.usermodel.*;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Component;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 첨부한 문서에서 글자만 뽑아 마크다운 모양의 글로 만든다. 그림은 읽지 않는다.
 * 쪽, 슬라이드, 시트, 제목은 # 으로 시작하는 줄로 남겨 모델이 필요한 곳을 찾아 읽게 한다.
 */
@Slf4j
@Component
public class DocumentTextExtractor {
    public static final List<String> EXTENSIONS = List.of("pdf", "docx", "xlsx", "pptx", "txt", "md");
    private static final Map<String, String> SAVE_AS = Map.of("doc", "docx", "xls", "xlsx", "ppt", "pptx", "hwp", "PDF", "hwpx", "PDF");
    private static final Pattern HEADING_STYLE = Pattern.compile("(?:heading|제목)\\s*([1-6])", Pattern.CASE_INSENSITIVE);
    private static final int MAX_LINE_LENGTH = 2000;
    private static final int TITLE_LENGTH = 60;
    // 압축을 풀면 아주 커지는 파일이 메모리를 다 쓰지 못하게 한다
    private static final long MAX_ENTRY_SIZE = 50L * 1024 * 1024;

    static {
        ZipSecureFile.setMaxEntrySize(MAX_ENTRY_SIZE);
    }

    private final AiProperties properties;
    // 큰 문서는 메모리를 많이 쓰므로 한 번에 두 개까지만 읽는다
    private final Semaphore slots = new Semaphore(2);

    public DocumentTextExtractor(AiProperties properties) {
        this.properties = properties;
    }

    /** @param notice 다 읽지 못한 것. 없으면 null */
    public record Extracted(String text, String notice) {
    }

    public Extracted extract(String fileName, byte[] bytes) {
        int dot = fileName.lastIndexOf('.');
        String extension = dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        if(SAVE_AS.containsKey(extension)) {
            throw AiException.badRequest(extension + " 파일은 읽을 수 없습니다. " + SAVE_AS.get(extension) + " 로 저장해 다시 올려주세요.");
        }
        if(!EXTENSIONS.contains(extension)) {
            throw AiException.badRequest("읽을 수 없는 파일 형식입니다. " + String.join(", ", EXTENSIONS) + " 파일을 올려주세요.");
        }
        if(!slots.tryAcquire()) {
            throw new AiException(503, "다른 문서를 읽고 있습니다. 잠시 뒤에 다시 올려주세요.");
        }
        try {
            Output out = new Output(properties.maxDocumentLength());
            try {
                switch (extension) {
                    case "pdf" -> pdf(bytes, out);
                    case "docx" -> docx(bytes, out);
                    case "xlsx" -> xlsx(bytes, out);
                    case "pptx" -> pptx(bytes, out);
                    default -> plain(bytes, out);
                }
            }
            catch (FullException e) {
                out.notices.add("문서가 길어 앞의 " + String.format("%,d", properties.maxDocumentLength()) + "자까지만 읽었습니다.");
            }
            if(!out.hasText) {
                throw AiException.badRequest("문서에서 글자를 찾지 못했습니다. 스캔하거나 그림으로 된 문서는 읽을 수 없습니다.");
            }
            return new Extracted(out.text.toString().strip(), out.notices.isEmpty() ? null : String.join(" ", out.notices));
        }
        catch (AiException e) {
            throw e;
        }
        catch (InvalidPasswordException e) {
            throw AiException.badRequest("암호가 걸린 문서입니다. 암호를 풀고 다시 올려주세요.");
        }
        catch (Exception e) {
            // 깨진 파일, 확장자만 바꾼 파일, 암호를 건 오피스 파일
            log.info("첨부 문서를 읽지 못했습니다 [{}]: {}", extension, e.toString());
            throw AiException.badRequest("문서를 읽지 못했습니다. 파일이 깨졌거나, 암호가 걸렸거나, 너무 클 수 있습니다.");
        }
        finally {
            slots.release();
        }
    }

    /** 정한 글자 수가 차면 읽기를 멈춘다 */
    private static class FullException extends RuntimeException {
        FullException() {
            super(null, null, false, false);
        }
    }

    private static class Output {
        final StringBuilder text = new StringBuilder();
        final List<String> notices = new ArrayList<>();
        final int max;
        boolean hasText;

        Output(int max) {
            this.max = max;
        }

        void heading(int level, String title) {
            text.append("\n").append("#".repeat(level)).append(" ").append(oneLine(title)).append("\n");
        }

        void lines(String content) {
            for(String raw : content.split("\\R")) {
                String line = raw.replace("\u0000", "").stripTrailing();
                hasText |= !line.isBlank();
                // 줄 번호로 나눠 읽으므로 한 줄이 너무 길지 않게 한다
                for(int from = 0; from == 0 || from < line.length(); from += MAX_LINE_LENGTH) {
                    text.append(line, from, Math.min(line.length(), from + MAX_LINE_LENGTH)).append("\n");
                }
                if(text.length() > max) {
                    text.setLength(Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max);
                    throw new FullException();
                }
            }
        }

        void row(List<String> cells) {
            if(cells.stream().anyMatch(cell -> !cell.isBlank())) {
                lines("| " + String.join(" | ", cells.stream().map(Output::oneLine).toList()) + " |");
            }
        }

        static String oneLine(String value) {
            return value == null ? "" : value.strip().replaceAll("\\s*\\R\\s*", " / ");
        }
    }

    private static void pdf(byte[] bytes, Output out) throws IOException {
        try(PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            List<String> blank = new ArrayList<>();
            for(int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(document).strip();
                if(text.isEmpty()) {
                    blank.add(String.valueOf(page));
                    continue;
                }
                String title = text.lines().findFirst().orElse("").strip();
                out.heading(2, page + "쪽: " + (title.length() > TITLE_LENGTH ? title.substring(0, TITLE_LENGTH) + "…" : title));
                out.lines(text);
            }
            if(!blank.isEmpty()) {
                out.notices.add(String.join(", ", blank.subList(0, Math.min(20, blank.size()))) + (blank.size() > 20 ? " 등 " + blank.size() : "") + "쪽은 글자가 없어 읽지 못했습니다.");
            }
        }
    }

    private static void docx(byte[] bytes, Output out) throws IOException {
        try(XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            pictures(document.getAllPictures().size(), out);
            body(document, document.getBodyElements(), out);
        }
    }

    private static void body(XWPFDocument document, List<IBodyElement> elements, Output out) {
        for(IBodyElement element : elements) {
            if(element instanceof XWPFParagraph paragraph) {
                int level = headingLevel(document, paragraph);
                if(level > 0 && !paragraph.getText().isBlank()) {
                    out.hasText = true;
                    out.heading(level, paragraph.getText());
                }
                else {
                    out.lines((paragraph.getNumID() == null ? "" : "- ") + paragraph.getText());
                }
            }
            else if(element instanceof XWPFTable table) {
                for(XWPFTableRow row : table.getRows()) {
                    out.row(row.getTableCells().stream().map(XWPFTableCell::getTextRecursively).toList());
                }
                out.lines("");
            }
            else if(element instanceof XWPFSDT control) {
                // 목차, 입력 상자
                out.lines(control.getContent().getText());
            }
        }
    }

    private static int headingLevel(XWPFDocument document, XWPFParagraph paragraph) {
        if(paragraph.getStyle() == null || document.getStyles() == null) {
            return 0;
        }
        XWPFStyle style = document.getStyles().getStyle(paragraph.getStyle());
        Matcher matcher = HEADING_STYLE.matcher(style == null || style.getName() == null ? paragraph.getStyle() : style.getName());
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static void pptx(byte[] bytes, Output out) throws IOException {
        try(XMLSlideShow show = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            pictures(show.getPictureData().size(), out);
            for(XSLFSlide slide : show.getSlides()) {
                out.heading(2, "슬라이드 " + slide.getSlideNumber() + (slide.getTitle() == null ? "" : ": " + Output.oneLine(slide.getTitle())));
                shapes(slide.getShapes(), out);
                if(slide.getNotes() != null) {
                    for(XSLFTextShape shape : slide.getNotes().getPlaceholders()) {
                        if(shape.getTextType() == org.apache.poi.sl.usermodel.Placeholder.BODY && !shape.getText().isBlank()) {
                            out.lines("노트: " + shape.getText());
                        }
                    }
                }
            }
        }
    }

    private static void shapes(List<XSLFShape> shapes, Output out) {
        for(XSLFShape shape : shapes) {
            if(shape instanceof XSLFTextShape text) {
                if(!text.getText().isBlank()) {
                    out.lines(text.getText());
                }
            }
            else if(shape instanceof XSLFTable table) {
                for(XSLFTableRow row : table.getRows()) {
                    out.row(row.getCells().stream().map(XSLFTableCell::getText).toList());
                }
            }
            else if(shape instanceof XSLFGroupShape group) {
                shapes(group.getShapes(), out);
            }
        }
    }

    // 큰 시트도 통째로 올리지 않고 흘려 읽는다
    private static void xlsx(byte[] bytes, Output out) throws Exception {
        try(OPCPackage file = OPCPackage.open(new ByteArrayInputStream(bytes))) {
            ReadOnlySharedStringsTable strings = new ReadOnlySharedStringsTable(file);
            XSSFReader reader = new XSSFReader(file);
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            while(sheets.hasNext()) {
                try(InputStream sheet = sheets.next()) {
                    out.heading(2, "시트: " + sheets.getSheetName());
                    XMLReader parser = XMLHelper.newXMLReader();
                    parser.setContentHandler(new XSSFSheetXMLHandler(reader.getStylesTable(), null, strings, new SheetRows(out),
                            new org.apache.poi.ss.usermodel.DataFormatter(Locale.KOREA), false));
                    parser.parse(new InputSource(sheet));
                }
            }
        }
    }

    private static class SheetRows implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final Output out;
        private final List<String> cells = new ArrayList<>();

        SheetRows(Output out) {
            this.out = out;
        }

        @Override
        public void startRow(int row) {
            cells.clear();
        }

        @Override
        public void cell(String reference, String value, XSSFComment comment) {
            // 빈 칸은 오지 않는다. 표의 열이 어긋나지 않게 채우되 멀리 떨어진 칸까지 채우지는 않는다
            int column = reference == null ? cells.size() : new org.apache.poi.ss.util.CellReference(reference).getCol();
            while(cells.size() < column && cells.size() < 100) {
                cells.add("");
            }
            cells.add(value == null ? "" : value);
        }

        @Override
        public void endRow(int row) {
            out.row(cells);
        }
    }

    private static void plain(byte[] bytes, Output out) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        }
        catch (CharacterCodingException e) {
            // 예전 윈도우 메모장
            text = new String(bytes, Charset.forName("MS949"));
        }
        out.lines(text.startsWith("\uFEFF") ? text.substring(1) : text);
    }

    private static void pictures(int count, Output out) {
        if(count > 0) {
            out.notices.add("그림 " + count + "개는 읽지 못했습니다.");
        }
    }
}
