package com.prometis.appbuilder.mcp.guide;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 화면빌더(VIEW_BUILDER) 컴포넌트와 화면 액션의 명세를 화면빌더 JS(static/ui/view-builder)에서 그대로 뽑는다.
 * 손으로 적은 문서가 아니라 지금 서버가 내려주는 JS 에서 읽으므로 화면빌더가 바뀌어도 어긋나지 않는다.
 * 이 JS 는 생성된 화면을 여는 모든 사용자의 브라우저로 이미 내려가는 공개 코드다.
 *
 * 컴포넌트: ComponentFactory.instanceMap 의 "type": new Class(...) → 그 클래스 파일의 componentOptions(기본 옵션),
 *           componentContainerConfig(자식을 받는 영역, allowedComponentIds), optionPanelView(옵션 패널 = 옵션 의미)
 * 액션: ActionsFactory.instanceMap 의 'TYPE': new Class(...) → actionOptions
 */
@Slf4j
@Component
public class ViewComponentCatalog {
    private static final String BASE = "classpath:static/ui/view-builder/";
    private static final Pattern FACTORY_ENTRY = Pattern.compile("[\"']([A-Za-z0-9_-]+)[\"']\\s*:\\s*new\\s+([A-Za-z0-9_]+)\\s*\\(");

    public record Entry(String type, String className, Map<String, String> sections) {
    }

    private final Map<String, Entry> components;
    private final Map<String, Entry> actions;

    public ViewComponentCatalog() {
        this.components = load("components/ComponentFactory.js", "components/",
                List.of("componentOptions", "componentContainerConfig", "afterAddComponent", "optionPanelView"));
        this.actions = load("actions/ActionsFactory.js", "actions/",
                List.of("actionOptions", "optionPanelView"));
    }

    public Map<String, Entry> components() {
        return components;
    }

    public Map<String, Entry> actions() {
        return actions;
    }

    private static Map<String, Entry> load(String factoryPath, String classFolder, List<String> methods) {
        Map<String, Entry> entries = new LinkedHashMap<>();
        String factory = read(BASE + factoryPath);
        if(factory == null) {
            return entries;
        }

        Matcher matcher = FACTORY_ENTRY.matcher(factory);
        while(matcher.find()) {
            String type = matcher.group(1);
            String className = matcher.group(2);
            String source = read(BASE + classFolder + className + ".js");
            Map<String, String> sections = new LinkedHashMap<>();
            if(source != null) {
                for(String method : methods) {
                    String body = methodBody(source, method);
                    if(body != null) {
                        sections.put(method, body);
                    }
                }
            }
            entries.put(type, new Entry(type, className, Collections.unmodifiableMap(sections)));
        }
        return Collections.unmodifiableMap(entries);
    }

    /**
     * "methodName(...) {" 로 시작하는 메소드의 본문(중괄호 안)을 돌려준다. 문자열/주석 안의 중괄호도 센다(옵션 정의 수준에서는 충분하다).
     */
    static String methodBody(String source, String method) {
        Matcher matcher = Pattern.compile("(?m)^\\s*" + Pattern.quote(method) + "\\s*\\([^)]*\\)\\s*\\{").matcher(source);
        if(!matcher.find()) {
            return null;
        }
        int start = matcher.end();
        int depth = 1;
        for(int i = start; i < source.length(); i++) {
            char c = source.charAt(i);
            if(c == '{') {
                depth++;
            }
            else if(c == '}') {
                depth--;
                if(depth == 0) {
                    return dedent(source.substring(start, i));
                }
            }
        }
        return null;
    }

    private static String dedent(String body) {
        List<String> lines = new ArrayList<>(Arrays.asList(body.split("\r?\n", -1)));
        while(!lines.isEmpty() && lines.get(0).isBlank()) lines.remove(0);
        while(!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) lines.remove(lines.size() - 1);
        int indent = Integer.MAX_VALUE;
        for(String line : lines) {
            if(!line.isBlank()) {
                int count = 0;
                while(count < line.length() && line.charAt(count) == ' ') count++;
                indent = Math.min(indent, count);
            }
        }
        StringBuilder out = new StringBuilder();
        for(String line : lines) {
            out.append(line.length() >= indent && indent != Integer.MAX_VALUE ? line.substring(indent) : line.strip()).append('\n');
        }
        return out.toString().stripTrailing();
    }

    private static String read(String location) {
        try {
            Resource resource = new PathMatchingResourcePatternResolver().getResource(location);
            if(!resource.exists()) {
                log.warn("화면빌더 파일이 없습니다: {}", location);
                return null;
            }
            return new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException e) {
            log.warn("화면빌더 파일을 읽지 못했습니다: {}", location);
            return null;
        }
    }
}
