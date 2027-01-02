package com.prometis.appbuilder.ai.document;

import com.prometis.appbuilder.mcp.tool.McpToolException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 질문 하나를 처리하는 동안 모델이 보는 첨부 문서. 짧으면 통째로, 길면 목차와 앞부분만 주고 나머지는 도구로 찾아 읽게 한다.
 */
public class AiDocuments {
    // 첨부한 문서를 모두 합쳐 이보다 짧으면 본문을 그대로 준다
    private static final int INLINE_LENGTH = 20_000;
    private static final int HEAD_LENGTH = 3_000;
    private static final int READ_LENGTH = 20_000;
    private static final int MAX_OUTLINE = 150;
    private static final int MAX_MATCHES = 40;
    private static final int MATCH_LENGTH = 300;

    private record Doc(Long id, String fileName, String notice, int length, List<String> lines) {
    }

    private final List<Doc> docs;

    public AiDocuments(List<AiDocument> documents) {
        this.docs = documents.stream().map(document -> new Doc(document.getId(), document.getFileName(), document.getNotice(),
                document.getTextLength(), document.getContent().lines().toList())).toList();
    }

    /** 질문 앞에 붙일 글. 문서가 없으면 빈 글 */
    public String describe() {
        if(docs.isEmpty()) {
            return "";
        }
        boolean inline = docs.stream().mapToInt(Doc::length).sum() <= INLINE_LENGTH;
        StringBuilder out = new StringBuilder("<documents>\n사용자가 이 대화에 첨부한 문서. 무엇을 만들지 알려주는 자료다.\n");
        for(Doc doc : docs) {
            out.append("\n## 문서 ").append(doc.id).append(": ").append(doc.fileName)
                    .append(" (").append(doc.lines.size()).append("줄, ").append(doc.length).append("자)\n");
            if(doc.notice != null) {
                out.append("주의: ").append(doc.notice).append("\n");
            }
            if(inline) {
                out.append("```\n").append(String.join("\n", doc.lines)).append("\n```\n");
                continue;
            }
            out.append("길어서 목차와 앞부분만 준다. 나머지는 search_document 로 찾고 read_document 로 읽는다.\n\n목차 (줄 번호):\n");
            List<String> outline = outline(doc);
            outline.stream().limit(MAX_OUTLINE).forEach(line -> out.append(line).append("\n"));
            if(outline.isEmpty()) {
                out.append("(없음)\n");
            }
            else if(outline.size() > MAX_OUTLINE) {
                out.append("... 외 ").append(outline.size() - MAX_OUTLINE).append("개\n");
            }
            out.append("\n앞부분:\n```\n");
            append(out, doc, 0, HEAD_LENGTH);
            out.append("```\n");
        }
        return out.append("</documents>\n\n").toString();
    }

    private static List<String> outline(Doc doc) {
        List<String> outline = new ArrayList<>();
        for(int i = 0; i < doc.lines.size(); i++) {
            String line = doc.lines.get(i);
            if(line.startsWith("#")) {
                outline.add((i + 1) + ": " + cut(line, 0));
            }
        }
        return outline;
    }

    // from 번째 줄부터 글자 수가 찰 때까지 붙이고, 다음에 읽을 줄을 돌려준다
    private static int append(StringBuilder out, Doc doc, int from, int maxLength) {
        int start = out.length();
        int line = from;
        while(line < doc.lines.size() && (line == from || out.length() - start + doc.lines.get(line).length() <= maxLength)) {
            out.append(doc.lines.get(line++)).append("\n");
        }
        return line;
    }

    public String read(long documentId, int line) {
        Doc doc = find(documentId);
        int from = Math.max(1, line) - 1;
        if(from >= doc.lines.size()) {
            throw new McpToolException("문서는 " + doc.lines.size() + "줄까지 있습니다.");
        }
        StringBuilder body = new StringBuilder();
        int next = append(body, doc, from, READ_LENGTH);
        return doc.fileName + " " + (from + 1) + "~" + next + "줄 (전체 " + doc.lines.size() + "줄)"
                + (next < doc.lines.size() ? ". 이어서 읽으려면 line: " + (next + 1) : ". 문서 끝") + "\n\n" + body;
    }

    /** 낱말이 모두 들어 있는 줄을 찾는다 */
    public String search(String query) {
        String[] words = query.strip().toLowerCase(Locale.ROOT).split("\\s+");
        if(words[0].isEmpty()) {
            throw new McpToolException("찾을 낱말(query)을 넣으세요.");
        }
        StringBuilder out = new StringBuilder();
        int matches = 0;
        for(Doc doc : docs) {
            String heading = "";
            for(int i = 0; i < doc.lines.size(); i++) {
                String line = doc.lines.get(i);
                if(line.startsWith("#")) {
                    heading = line;
                }
                String lower = line.toLowerCase(Locale.ROOT);
                if(!java.util.Arrays.stream(words).allMatch(lower::contains)) {
                    continue;
                }
                if(++matches <= MAX_MATCHES) {
                    out.append("- 문서 ").append(doc.id).append(", ").append(i + 1).append("줄")
                            .append(heading.isEmpty() || heading.equals(line) ? "" : " (" + cut(heading, 0) + ")")
                            .append(": ").append(cut(line, lower.indexOf(words[0]))).append("\n");
                }
            }
        }
        if(matches == 0) {
            return "찾지 못했습니다. 한 줄에 낱말이 모두 있어야 찾습니다. 낱말을 줄이거나 다른 말로 찾아보세요.";
        }
        return matches > MAX_MATCHES ? out + "... 모두 " + matches + "줄입니다. 낱말을 더해 좁히세요.\n" : out.toString();
    }

    private Doc find(long id) {
        if(docs.isEmpty()) {
            throw new McpToolException("첨부한 문서가 없습니다.");
        }
        return docs.stream().filter(doc -> doc.id == id).findFirst().orElseThrow(() -> new McpToolException("문서 " + id + " 이 없습니다. 있는 문서: "
                + String.join(", ", docs.stream().map(doc -> doc.id + " (" + doc.fileName + ")").toList())));
    }

    // 찾은 낱말이 보이게 그 둘레만 남긴다
    private static String cut(String line, int around) {
        if(line.length() <= MATCH_LENGTH) {
            return line;
        }
        int from = Math.max(0, Math.min(around - MATCH_LENGTH / 3, line.length() - MATCH_LENGTH));
        return (from > 0 ? "…" : "") + line.substring(from, from + MATCH_LENGTH) + (from + MATCH_LENGTH < line.length() ? "…" : "");
    }
}
