package com.prometis.appbuilder.console.app.deploy.dsl;

import com.prometis.appbuilder.mcp.guide.ViewComponentCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 화면빌더 컴포넌트 트리 검증. 옵션 이름은 실제 화면빌더 JS 에서 읽는다.
 */
class ViewContentRuleTest {
    private static List<DslIssue> check(String content) throws Exception {
        return ViewContentRule.check("v.json", DslJson.read(content));
    }

    private static List<String> messages(String content, DslIssue.Level level) throws Exception {
        return check(content).stream().filter(issue -> issue.level() == level).map(DslIssue::message).toList();
    }

    private static List<String> errors(String content) throws Exception {
        return messages(content, DslIssue.Level.ERROR);
    }

    private static List<String> warnings(String content) throws Exception {
        return messages(content, DslIssue.Level.WARNING);
    }

    @Test
    void 화면빌더_JS_에서_옵션_이름을_읽는다() {
        new ViewComponentCatalog().components().keySet().stream().filter(type -> !type.equals("layout"))
                .forEach(type -> assertTrue(ViewContentRule.optionsOf(type).contains("id"), type));
        assertEquals(Set.of("id", "className", "htmlContent"), ViewContentRule.optionsOf("custom-html"));
        assertEquals(Set.of("id", "label", "icon", "variant", "action"), ViewContentRule.optionsOf("button"));
        // 안쪽 항목의 이름은 옵션이 아니다
        assertTrue(ViewContentRule.optionsOf("radio").contains("items"));
        assertFalse(ViewContentRule.optionsOf("radio").contains("value"));

        // 규칙에 적은 이름이 화면빌더에서 바뀌거나 없어지면 알 수 있게 한다
        ViewContentRule.REQUIRED.forEach((type, names) -> assertTrue(ViewContentRule.optionsOf(type).containsAll(names), type));
        ViewContentRule.RECOMMENDED.forEach((type, names) -> assertTrue(ViewContentRule.optionsOf(type).containsAll(names), type));
    }

    @Test
    void 카드_본문을_빼먹고_옵션을_생략하면_오류다() throws Exception {
        List<String> errors = errors("""
                [{"id": "row1", "type": "row", "children": [
                  {"id": "card_form", "type": "card", "size": "col-12", "title": "입력", "children": [
                    {"id": "form1", "type": "form", "dataProvider": "f", "children": [
                      {"id": "minutes", "type": "input", "field": "minutes", "label": "분"}]}]},
                  {"id": "card_result", "type": "card", "size": "col-12", "title": "결과", "useCardHeader": true, "children": [
                    {"id": "result", "type": "custom-html", "html": "<p>안내</p>"}]}]}]
                """);

        assertEquals(5, errors.size(), errors.toString());
        assertTrue(errors.stream().anyMatch(message -> message.contains("'card_form'") && message.contains("useCardHeader")));
        assertTrue(errors.stream().anyMatch(message -> message.contains("'card_form'") && message.contains("card-body") && message.endsWith("form")));
        // 본문 없이 둔 안내 글도 버튼 영역에 들어간다
        assertTrue(errors.stream().anyMatch(message -> message.contains("'card_result'") && message.contains("버튼 영역")));
        assertTrue(errors.stream().anyMatch(message -> message.contains("'minutes'") && message.contains("editable")));
        assertTrue(errors.stream().anyMatch(message -> message.contains("'result'") && message.contains("htmlContent")));
    }

    @Test
    void 그려지지_않는_구조는_오류다() throws Exception {
        assertEquals(1, errors("{\"type\": \"row\"}").size());
        assertEquals(1, errors("[{\"type\": \"table\", \"id\": \"t\"}]").size());
        assertEquals(1, errors("[{\"type\": \"layout\", \"id\": \"layout\", \"children\": []}]").size());
        assertEquals(1, errors("[{\"type\": \"button\", \"id\": \"b\", \"label\": \"b\", \"children\": [{\"type\": \"row\", \"id\": \"r\"}]}]").size());
        assertEquals(1, errors("[{\"type\": \"card\", \"id\": \"c\", \"size\": \"col-12\", \"useCardHeader\": true}]").size());
    }

    @Test
    void 모양만_흐트러지거나_무시되는_것은_경고다() throws Exception {
        String content = """
                [{"type": "row", "id": "row1", "children": [
                  {"type": "card", "id": "c1", "size": "col-12", "title": "제목", "useCardHeader": false, "children": [
                    {"type": "button", "id": "b1", "label": "저장", "color": "red"}]},
                  {"type": "input", "id": "b1", "label": "이름", "editable": true}]}]
                """;
        assertEquals(List.of(), errors(content));
        List<String> warnings = warnings(content);
        assertEquals(4, warnings.size(), warnings.toString());
        assertTrue(warnings.stream().anyMatch(message -> message.contains("color")));
        assertTrue(warnings.stream().anyMatch(message -> message.contains("size, horizontal, labelWidth")));
        assertTrue(warnings.stream().anyMatch(message -> message.contains("헤더를 끈 카드")));
        assertTrue(warnings.stream().anyMatch(message -> message.contains("id 가 겹칩니다")));
    }

    @Test
    void 화면빌더가_저장한_모양은_통과한다() throws Exception {
        assertEquals(List.of(), ViewContentRule.check("v.json", null));
        // 나중에 생긴 옵션(mobileSize, variant 등)이 없는 예전 화면도 통과한다
        assertEquals(List.of(), check("""
                [{"type": "row", "id": "row1", "children": [
                  {"type": "card", "id": "card1", "size": "col-12", "title": "", "useCardHeader": true, "children": [
                    {"type": "button", "id": "button1", "label": "조회", "icon": "", "action": ""},
                    {"type": "card-body", "id": "card-body1", "children": [
                      {"type": "row", "id": "row2", "children": [{"type": "input", "id": "input1", "size": "col-auto", "width": "250px", "label": "", "labelWidth": "120px", "horizontal": false, "editable": false, "hidden": false}]}]}]}]}]
                """));
    }

    @Test
    void 본문_없이_custom_html_만_두면_버튼_영역에_들어가므로_알린다() throws Exception {
        String card = "[{\"type\": \"row\", \"id\": \"r\", \"children\": [{\"type\": \"card\", \"id\": \"c\", \"size\": \"col-12\", \"title\": \"t\", \"useCardHeader\": true, \"children\": ["
                + "{\"type\": \"custom-html\", \"id\": \"h\", \"htmlContent\": \"<p>안내</p>\"}%s]}]}]";
        assertEquals(1, errors(card.formatted("")).size());

        String emptyBody = card.formatted(", {\"type\": \"card-body\", \"id\": \"b\", \"children\": []}");
        assertEquals(List.of(), errors(emptyBody));
        assertEquals(1, warnings(emptyBody).size());

        // 본문이 따로 있으면 헤더에 둔 것이다
        assertEquals(List.of(), check(card.formatted(", {\"type\": \"card-body\", \"id\": \"b\", \"children\": [{\"type\": \"form\", \"id\": \"f\", \"dataProvider\": \"x\"}]}")));
    }

    @Test
    void 입력칸은_row_안에_있어야_하고_row_에는_size_있는_것만_둔다() throws Exception {
        String input = "{\"type\": \"input\", \"id\": \"i\", \"size\": \"col-6\", \"label\": \"\", \"labelWidth\": \"\", \"horizontal\": false, \"editable\": true}";
        String view = "[{\"type\": \"row\", \"id\": \"r\", \"children\": [{\"type\": \"col\", \"id\": \"c\", \"size\": \"col-12\", \"children\": ["
                + "{\"type\": \"form\", \"id\": \"f\", \"dataProvider\": \"x\", \"children\": [%s]}]}]}]";

        List<DslIssue> direct = check(view.formatted(input));
        assertEquals(1, direct.size(), direct.toString());
        assertFalse(direct.get(0).isError(), "예전에 저장한 화면의 커밋은 막지 않는다");
        assertTrue(direct.get(0).message().contains("form 'f'") && direct.get(0).message().endsWith("input"), direct.toString());
        assertEquals(List.of(), check(view.formatted("{\"type\": \"row\", \"id\": \"r2\", \"children\": [" + input + "]}")));

        assertEquals(1, check("[" + input + "]").size());
        List<DslIssue> inRow = check("[{\"type\": \"row\", \"id\": \"r\", \"children\": [{\"type\": \"form\", \"id\": \"f\", \"dataProvider\": \"x\"}]}]");
        assertEquals(1, inRow.size(), inRow.toString());
        assertTrue(inRow.get(0).message().contains("col 로 감싸거나"));
    }
}
