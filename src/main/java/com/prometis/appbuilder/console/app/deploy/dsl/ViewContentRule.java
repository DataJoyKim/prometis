package com.prometis.appbuilder.console.app.deploy.dsl;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.mcp.guide.ViewComponentCatalog;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VIEW_BUILDER 화면의 컴포넌트 트리(content)를 검사한다. 컴포넌트와 옵션 이름은 화면빌더 JS 에서 읽는다 (ViewComponentCatalog).
 * 화면은 생략한 옵션에 기본값을 채우지 않으므로 빠진 옵션도 본다.
 *
 * ERROR : 내용이 그려지지 않거나 쓸 수 없는 것
 * WARNING : 모양이 흐트러지거나 확인이 필요한 것. 옵션이 늘기 전에 저장한 화면도 커밋할 수 있어야 하므로 막지 않는다
 */
public final class ViewContentRule {
    private static final String ROOT = "content";
    private static final String ROW = "row";
    private static final String CARD = "card";
    private static final String CARD_BODY = "card-body";
    private static final String HEADER_OPTION = "useCardHeader";
    private static final Set<String> CARD_HEADER_TYPES = Set.of("button", "custom-html");
    private static final Pattern OPTION_NAME = Pattern.compile("\\s*[\"']?([A-Za-z_]\\w*)[\"']?\\s*:");

    // 없으면 "undefined" 가 보이거나, 읽기 전용이 되거나, 그리다가 오류가 나는 옵션
    static final Map<String, List<String>> REQUIRED = Map.ofEntries(
            Map.entry(CARD, List.of(HEADER_OPTION)),
            Map.entry("button", List.of("label")),
            Map.entry("custom-html", List.of("htmlContent")),
            Map.entry("input", List.of("id", "editable")),
            Map.entry("textarea", List.of("id", "editable")),
            Map.entry("date-input", List.of("id", "editable")),
            Map.entry("checkbox", List.of("id", "editable")),
            Map.entry("toggle", List.of("id", "editable")),
            Map.entry("radio", List.of("id", "editable", "items")),
            Map.entry("select", List.of("id")),
            Map.entry("sheet", List.of("id", "columns", "width", "height")),
            Map.entry("grid", List.of("id", "columns", "width", "height")),
            Map.entry("barline-chart", List.of("id", "width", "height", "seriesSetting")),
            Map.entry("pie-chart", List.of("id", "width", "height"))
    );
    private static final List<String> FIELD_LAYOUT = List.of("size", "horizontal", "labelWidth");
    // 없으면 배치가 흐트러지는 옵션
    static final Map<String, List<String>> RECOMMENDED = Map.of(
            CARD, List.of("size"),
            "col", List.of("size"),
            "input", FIELD_LAYOUT,
            "textarea", FIELD_LAYOUT,
            "date-input", FIELD_LAYOUT,
            "checkbox", FIELD_LAYOUT,
            "toggle", FIELD_LAYOUT,
            "radio", FIELD_LAYOUT,
            "select", FIELD_LAYOUT
    );

    private record Spec(Set<String> options, boolean container) {
    }

    private static final Map<String, Spec> SPECS = loadSpecs();

    private final String path;
    private final List<DslIssue> issues = new ArrayList<>();
    private final Map<String, String> ids = new HashMap<>();

    private ViewContentRule(String path) {
        this.path = path;
    }

    static List<DslIssue> check(String path, JsonNode content) {
        ViewContentRule rule = new ViewContentRule(path);
        if(content == null || content.isNull()) {
            return rule.issues;
        }
        if(!content.isArray()) {
            rule.error(ROOT, "컴포넌트의 배열이어야 합니다.");
            return rule.issues;
        }
        rule.checkPlacement(content, ROOT, ROOT);
        rule.checkAll(content, ROOT);
        return rule.issues;
    }

    /** 화면 액션(actions/{actionName}/metadata.json) 하나의 문제 */
    public static List<DslIssue> checkAction(String path, JsonNode action) {
        return ViewActionRule.check(path, action);
    }

    /** 화면 문서(metadata.json) 하나의 컴포넌트 문제. 파일 유형 화면이면 비어 있다 */
    public static List<DslIssue> checkView(String path, JsonNode view) {
        return "FILE".equals(view.path("type").asText()) ? List.of() : check(path, view.get("content"));
    }

    /** 이 규칙이 찾은 문제인지 */
    public static boolean isContentIssue(DslIssue issue) {
        return issue.message().startsWith(ROOT);
    }

    /** 타입별 옵션 이름. 화면빌더 JS 를 읽지 못하면 비어 있다 */
    static Set<String> optionsOf(String type) {
        Spec spec = SPECS.get(type);
        return spec == null ? Set.of() : spec.options;
    }

    private void checkAll(JsonNode components, String parent) {
        for(int i = 0; i < components.size(); i++) {
            checkComponent(components.get(i), parent + "[" + i + "]");
        }
    }

    private void checkComponent(JsonNode component, String position) {
        if(!component.isObject()) {
            error(position, "컴포넌트 객체여야 합니다.");
            return;
        }

        String type = component.path("type").asText("");
        String where = position + " " + type + (component.path("id").asText("").isEmpty() ? "" : " '" + component.path("id").asText() + "'");
        if("layout".equals(type)) {
            error(where, "layout 은 화면빌더가 씌우는 틀이라 content 에 넣으면 안의 컴포넌트가 그려지지 않습니다. 안의 컴포넌트만 두세요.");
            return;
        }

        Spec spec = SPECS.get(type);
        if(spec == null) {
            if(!SPECS.isEmpty()) {
                error(where, "없는 컴포넌트 type 이라 그려지지 않습니다. 쓸 수 있는 type: " + String.join(", ", new TreeSet<>(SPECS.keySet())));
            }
        }
        else {
            checkOptions(component, type, spec, where);
        }
        checkId(component, where);
        checkChildren(component, type, spec, position, where);
    }

    private void checkOptions(JsonNode component, String type, Spec spec, String where) {
        List<String> missing = missing(component, REQUIRED.getOrDefault(type, List.of()));
        if(!missing.isEmpty()) {
            error(where, "필요한 옵션이 없습니다: " + String.join(", ", missing) + ". 생략한 옵션에는 기본값이 들어가지 않습니다.");
        }
        List<String> recommended = missing(component, RECOMMENDED.getOrDefault(type, List.of()));
        if(!recommended.isEmpty()) {
            warning(where, "배치가 흐트러질 수 있습니다. 없는 옵션: " + String.join(", ", recommended));
        }
        if(CARD.equals(type) && component.path(HEADER_OPTION).asBoolean() && !component.hasNonNull("title")) {
            error(where, "헤더를 쓰는 카드에 title 이 없어 제목이 undefined 로 보입니다.");
        }
        for(String name : List.of("columns", "items", "seriesSetting")) {
            if(REQUIRED.getOrDefault(type, List.of()).contains(name) && component.hasNonNull(name) && !component.get(name).isArray()) {
                error(where, name + " 는 배열이어야 합니다.");
            }
        }

        List<String> unknown = new ArrayList<>();
        component.fieldNames().forEachRemaining(name -> {
            if(!spec.options.contains(name) && !name.equals("type") && !name.equals("children")) {
                unknown.add(name);
            }
        });
        if(!unknown.isEmpty() && !spec.options.isEmpty()) {
            warning(where, "없는 옵션이라 무시됩니다: " + String.join(", ", unknown) + ". 쓸 수 있는 옵션: " + String.join(", ", spec.options));
        }
    }

    private static List<String> missing(JsonNode component, List<String> names) {
        return names.stream().filter(name -> !component.hasNonNull(name)).toList();
    }

    private void checkId(JsonNode component, String where) {
        String id = component.path("id").asText("");
        if(id.isEmpty()) {
            return;
        }
        String first = ids.putIfAbsent(id, where);
        if(first != null) {
            warning(where, "id 가 겹칩니다. 먼저 쓴 곳: " + first);
        }
    }

    private void checkChildren(JsonNode component, String type, Spec spec, String position, String where) {
        JsonNode children = component.get("children");
        if(children == null || children.isNull()) {
            return;
        }
        if(!children.isArray()) {
            error(where, "children 은 배열이어야 합니다.");
            return;
        }
        if(!children.isEmpty() && spec != null && !spec.container) {
            error(where, type + " 은 children 을 그리지 않습니다.");
            return;
        }
        if(CARD.equals(type)) {
            checkCardChildren(component, children, where);
        }
        else {
            checkPlacement(children, type, where);
        }
        checkAll(children, position + ".children");
    }

    // size(col-*)는 부모가 row 일 때만 너비로 쓰인다. 반대로 row 바로 아래에 size 가 없는 것을 두면 너비가 줄고 여백이 어긋난다.
    // 예전에 저장한 화면도 커밋할 수 있어야 하므로 경고다
    private void checkPlacement(JsonNode children, String parentType, String where) {
        boolean inRow = ROW.equals(parentType);
        Set<String> misplaced = new LinkedHashSet<>();
        for(JsonNode child : children) {
            String type = child.path("type").asText("");
            Spec spec = SPECS.get(type);
            if(spec != null && spec.options.contains("size") != inRow) {
                misplaced.add(type);
            }
        }
        if(misplaced.isEmpty()) {
            return;
        }
        String names = String.join(", ", misplaced);
        if(inRow) {
            warning(where, "row 바로 아래에는 col, card, 입력칸처럼 size 가 있는 것만 둡니다. col 로 감싸거나 row 밖으로 옮기세요: " + names);
        }
        else {
            warning(where, "size 가 있는 컴포넌트는 row 안에 있어야 배치가 맞습니다. {\"type\": \"row\", \"id\": \"...\", \"children\": [ ... ]} 를 만들고 그 children 으로 옮기세요: " + names);
        }
    }

    private void checkCardChildren(JsonNode card, JsonNode children, String where) {
        Set<String> misplaced = new LinkedHashSet<>();
        boolean header = false;
        boolean html = false;
        boolean body = false;
        boolean bodyFilled = false;
        for(JsonNode child : children) {
            String type = child.path("type").asText("");
            if(CARD_HEADER_TYPES.contains(type)) {
                header = true;
                html |= type.equals("custom-html");
            }
            else if(CARD_BODY.equals(type)) {
                body = true;
                bodyFilled |= !child.path("children").isEmpty();
            }
            else {
                misplaced.add(type);
            }
        }
        if(!misplaced.isEmpty()) {
            error(where, "card 바로 아래에는 card-body(본문)와 button, custom-html(헤더 오른쪽)만 둘 수 있습니다. "
                    + "나머지는 버튼 영역으로 가거나 보이지 않습니다. {\"type\": \"card-body\", \"id\": \"...\", \"children\": [ ... ]} 를 직접 만들고 그 children 으로 옮기세요: " + String.join(", ", misplaced));
        }
        if(html && !bodyFilled) {
            String message = "custom-html 이 card 바로 아래에 있어 본문이 아니라 헤더의 버튼 영역에 들어갑니다. 본문 내용이면 card-body 의 children 으로 옮기세요.";
            if(body) {
                warning(where, message);
            }
            else {
                error(where, message);
            }
        }
        // 콘솔에서 헤더를 끄면 헤더에 있던 버튼이 남으므로, 일부러 끈 카드(false)는 알리기만 한다
        if(header && card.hasNonNull(HEADER_OPTION) && !card.get(HEADER_OPTION).asBoolean()) {
            warning(where, "헤더를 끈 카드(useCardHeader: false)라 바로 아래의 button, custom-html 이 보이지 않습니다.");
        }
    }

    private void error(String where, String message) {
        issues.add(DslIssue.error(path, where + " : " + message));
    }

    private void warning(String where, String message) {
        issues.add(DslIssue.warning(path, where + " : " + message));
    }

    private static Map<String, Spec> loadSpecs() {
        Map<String, Spec> specs = new LinkedHashMap<>();
        new ViewComponentCatalog().components().forEach((type, entry) -> {
            if(!type.equals("layout")) {
                specs.put(type, new Spec(optionNames(entry.sections().getOrDefault("componentOptions", "")),
                        entry.sections().containsKey("componentContainerConfig")));
            }
        });
        return specs;
    }

    // "return { id: ..., size: 'col-auto', items: [ {label: ...} ] };" 에서 맨 바깥 이름만 모은다
    static Set<String> optionNames(String source) {
        Set<String> names = new LinkedHashSet<>();
        int start = source.indexOf('{');
        int depth = 0;
        for(int i = Math.max(start, 0); i < source.length() && start >= 0; i++) {
            char c = source.charAt(i);
            if(c == '\'' || c == '"' || c == '`') {
                i = source.indexOf(c, i + 1);
                if(i < 0) {
                    break;
                }
                continue;
            }
            if(c == '{' || c == '[' || c == '(') {
                depth++;
            }
            else if(c == '}' || c == ']' || c == ')') {
                depth--;
            }
            if(depth == 1 && (c == ',' || i == start)) {
                Matcher matcher = OPTION_NAME.matcher(source).region(i + 1, source.length());
                if(matcher.lookingAt()) {
                    names.add(matcher.group(1));
                }
            }
        }
        return Collections.unmodifiableSet(names);
    }
}
