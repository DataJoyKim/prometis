package com.prometis.appbuilder.mcp.guide;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * MCP 지식 도구가 돌려주는 문서와 예시. 원본은 src/main/resources/mcp/ 아래에 있고 서버와 함께 배포된다.
 *   mcp/guide/{topic}.md              : get_guide
 *   mcp/node/{FUNCTION_TYPE}.md       : get_node_spec
 *   mcp/view/{name}.md                : get_view_component_spec 의 개요
 *   mcp/example/{pattern}/README.md   : get_example 의 설명 (첫 줄 '# 제목')
 *   mcp/example/{pattern}/files/**    : 예시 DSL. 경로는 애플리케이션 폴더 아래 경로다 (workflow/query/EMP_LIST/query.sql)
 */
@Slf4j
@Component
public class McpGuideContent {
    private static final String ROOT = "mcp/";

    private final Map<String, String> guides;
    private final Map<String, String> nodes;
    private final Map<String, String> views;
    private final Map<String, Example> examples;

    public record Example(String pattern, String title, String readme, Map<String, String> files) {
    }

    public McpGuideContent() {
        this.guides = loadMarkdown("guide");
        this.nodes = loadMarkdown("node");
        this.views = loadMarkdown("view");
        this.examples = loadExamples();
    }

    public Map<String, String> guides() {
        return guides;
    }

    public Map<String, String> nodes() {
        return nodes;
    }

    public Map<String, String> views() {
        return views;
    }

    public Map<String, Example> examples() {
        return examples;
    }

    private static Map<String, String> loadMarkdown(String folder) {
        Map<String, String> result = new TreeMap<>();
        for(Resource resource : resources("classpath*:" + ROOT + folder + "/*.md")) {
            String name = Objects.requireNonNull(resource.getFilename());
            result.put(name.substring(0, name.length() - ".md".length()), read(resource));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Example> loadExamples() {
        Map<String, String> readmes = new TreeMap<>();
        Map<String, Map<String, String>> files = new TreeMap<>();

        for(Resource resource : resources("classpath*:" + ROOT + "example/**/*")) {
            String path = relativePath(resource, ROOT + "example/");
            // 폴더(파일 시스템에서는 읽을 수 없는 자원, jar 에서는 / 로 끝나는 항목)는 건너뛴다
            if(path == null || path.endsWith("/") || !resource.isReadable()) {
                continue;
            }
            int slash = path.indexOf('/');
            if(slash <= 0) {
                continue;
            }
            String pattern = path.substring(0, slash);
            String rest = path.substring(slash + 1);
            if(rest.equals("README.md")) {
                readmes.put(pattern, read(resource));
            }
            else if(rest.startsWith("files/") && rest.length() > "files/".length()) {
                files.computeIfAbsent(pattern, p -> new TreeMap<>()).put(rest.substring("files/".length()), read(resource));
            }
        }

        Map<String, Example> result = new TreeMap<>();
        for(String pattern : readmes.keySet()) {
            String readme = readmes.get(pattern);
            String title = readme.lines().findFirst().map(line -> line.replaceFirst("^#+\\s*", "").trim()).orElse(pattern);
            result.put(pattern, new Example(pattern, title, readme, Collections.unmodifiableMap(files.getOrDefault(pattern, Map.of()))));
        }
        return Collections.unmodifiableMap(result);
    }

    private static String relativePath(Resource resource, String marker) {
        try {
            String url = URLDecoder.decode(resource.getURL().toString(), StandardCharsets.UTF_8).replace('\\', '/');
            int index = url.lastIndexOf(marker);
            return index < 0 ? null : url.substring(index + marker.length());
        }
        catch (IOException e) {
            return null;
        }
    }

    private static Resource[] resources(String pattern) {
        try {
            return new PathMatchingResourcePatternResolver().getResources(pattern);
        }
        catch (IOException e) {
            log.warn("MCP 문서를 찾지 못했습니다: {}", pattern);
            return new Resource[0];
        }
    }

    private static String read(Resource resource) {
        try {
            if(!resource.isReadable()) {
                return "";
            }
            return new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
        catch (IOException e) {
            return "";
        }
    }
}
