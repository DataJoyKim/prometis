package com.prometis.appbuilder.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.app.restapi.RestApiService;
import com.prometis.appbuilder.app.view.ViewSourceStorage;
import com.prometis.appbuilder.console.app.deploy.dsl.*;
import com.prometis.appbuilder.mcp.guide.McpGuideContent;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import com.prometis.appbuilder.mcp.tool.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MCP 의 메타데이터/검증 도구: 예시가 검증을 통과하는지, 애플리케이션끼리 섞이지 않는지, 아무것도 저장하지 않는지 본다.
 */
@DataJpaTest
@Import({DslExporter.class, DslValidator.class, DslImporter.class, ViewSourceStorage.class, RestApiService.class,
        McpGuideContent.class, DslCheckService.class, ValidateDslTool.class, PreviewChangesTool.class,
        ListMetadataTool.class, GetMetadataTool.class, GetExampleTool.class, ListDatasourcesTool.class,
        com.prometis.appbuilder.mcp.token.McpSettingService.class, McpDslToolsTest.Config.class})
class McpDslToolsTest {
    private static final String MINE = "mine";
    private static final String OTHER = "other";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_FILES = 30;

    @TempDir
    static Path viewRoot;

    @DynamicPropertySource
    static void viewRootPath(DynamicPropertyRegistry registry) {
        registry.add("platform.view.root-path", () -> viewRoot.toString());
    }

    @TestConfiguration
    static class Config {
        @Bean
        McpProperties mcpProperties() {
            return new McpProperties(null, null, null, null, null, MAX_FILES, null, null, null, null);
        }
    }

    @Autowired private McpGuideContent guideContent;
    @Autowired private DslValidator dslValidator;
    @Autowired private DslExporter dslExporter;
    @Autowired private DslImporter dslImporter;
    @Autowired private ValidateDslTool validateDslTool;
    @Autowired private PreviewChangesTool previewChangesTool;
    @Autowired private ListMetadataTool listMetadataTool;
    @Autowired private GetMetadataTool getMetadataTool;
    @Autowired private ListDatasourcesTool listDatasourcesTool;
    @Autowired private EntityManager entityManager;

    private static McpPrincipal principal(String applicationId) {
        return new McpPrincipal(1L, applicationId, 1L, EnumSet.allOf(McpScope.class));
    }

    private Map<String, String> exampleFiles(String pattern, String applicationId) {
        McpGuideContent.Example example = guideContent.examples().get(pattern);
        assertNotNull(example, pattern);
        Map<String, String> files = new TreeMap<>();
        example.files().forEach((path, content) -> files.put(applicationId + "/" + path, content));
        return files;
    }

    // 예시 DSL 을 다른 애플리케이션에 실제로 넣어 둔다 (콘솔 Deploy 와 같은 경로)
    private void importExample(String pattern, String applicationId) {
        Map<String, DslFile> local = new TreeMap<>();
        Map<String, String> remote = new TreeMap<>();
        guideContent.examples().get(pattern).files().forEach(remote::put);
        DslImportPlanner.Plan plan = DslImportPlanner.plan(applicationId, local, remote, true);
        dslImporter.apply(applicationId, plan.changes());
        entityManager.flush();
        entityManager.clear();
    }

    private static ObjectNode filesArgument(Map<String, String> files) {
        ObjectNode arguments = MAPPER.createObjectNode();
        ObjectNode node = arguments.putObject("files");
        files.forEach(node::put);
        return arguments;
    }

    @Test
    void 예시는_모두_검증을_통과한다() {
        assertFalse(guideContent.examples().isEmpty());
        for(String pattern : guideContent.examples().keySet()) {
            List<DslIssue> issues = dslValidator.validate("ex", exampleFiles(pattern, "ex"));
            assertFalse(DslValidator.hasError(issues), pattern + " " + issues);
            // AI 가 그대로 따라 쓰므로 화면 컴포넌트는 경고도 없어야 한다
            assertTrue(issues.stream().noneMatch(issue -> issue.message().startsWith("content")), pattern + " " + issues);
        }
    }

    // 검증기가 보지 않는 DB 제약(NOT NULL 등)까지: 예시를 실제로 반영하고 다시 내보내면 같은 파일 목록이 나와야 한다
    @Test
    void 예시는_실제로_반영된다() {
        for(String pattern : guideContent.examples().keySet()) {
            String applicationId = "apply-" + pattern;
            importExample(pattern, applicationId);

            Set<String> exported = new TreeSet<>();
            dslExporter.export(applicationId).forEach(file -> exported.add(file.path().substring(applicationId.length() + 1)));
            assertEquals(new TreeSet<>(guideContent.examples().get(pattern).files().keySet()), exported, pattern);
        }
    }

    @Test
    void 가이드와_노드_설명이_모든_노드를_덮는다() {
        for(var type : com.prometis.appbuilder.app.node.code.FunctionType.values()) {
            assertTrue(guideContent.nodes().containsKey(type.name()), "노드 설명 없음: " + type);
        }
        assertTrue(guideContent.guides().containsKey("index"));
        assertTrue(guideContent.guides().containsKey("dsl-structure"));
        assertTrue(guideContent.views().containsKey("overview"));
    }

    @Test
    void 검증과_미리보기는_아무것도_저장하지_않는다() {
        List<DslFile> before = dslExporter.export(MINE);
        ObjectNode arguments = filesArgument(exampleFiles("list-search", MINE));

        McpToolResult validated = validateDslTool.call(principal(MINE), arguments);
        assertTrue(validated.text().startsWith("# 검증 통과"), validated.text());

        McpToolResult preview = previewChangesTool.call(principal(MINE), arguments);
        assertTrue(preview.text().contains("**CREATE** Workflow `EMP_LIST`"), preview.text());

        entityManager.clear();
        assertEquals(before, dslExporter.export(MINE));
    }

    @Test
    void 검증은_참조가_깨지면_오류를_돌려준다() {
        Map<String, String> files = new TreeMap<>(exampleFiles("list-search", MINE));
        files.remove(MINE + "/workflow/query/EMP_LIST/query.sql");

        McpToolResult result = validateDslTool.call(principal(MINE), filesArgument(files));
        assertTrue(result.text().startsWith("# 검증 실패"), result.text());
        assertTrue(result.text().contains("SQL 파일이 없습니다"), result.text());
    }

    // DB 의 NOT NULL 을 배포 전에 검증에서 알려준다
    @Test
    void 검증은_하위_행의_필수값을_본다() {
        Map<String, String> files = new TreeMap<>(exampleFiles("rest-detail", MINE));
        String workflowPath = MINE + "/workflow/workflow/EMP_DETAIL.json";
        files.put(workflowPath, files.get(workflowPath).replace("\"functionName\": \"\"", "\"functionName\": null"));
        String queryPath = MINE + "/workflow/query/EMP_DETAIL/metadata.json";
        files.put(queryPath, files.get(queryPath).replace("\"autoValueType\": \"DEFAULT\"", "\"autoValueType\": null"));

        String text = validateDslTool.call(principal(MINE), filesArgument(files)).text();
        assertTrue(text.contains("노드 [c1] 의 functionName 이 없습니다"), text);
        assertTrue(text.contains("params[0] 의 autoValueType 값이 없습니다"), text);
    }

    @Test
    void 다른_애플리케이션_경로는_받지_않는다() {
        ObjectNode otherPath = filesArgument(Map.of(OTHER + "/workflow/workflow/X.json", "{}"));
        assertThrows(McpToolException.class, () -> validateDslTool.call(principal(MINE), otherPath));

        ObjectNode escape = filesArgument(Map.of(MINE + "/../" + OTHER + "/workflow/workflow/X.json", "{}"));
        assertThrows(McpToolException.class, () -> validateDslTool.call(principal(MINE), escape));

        ObjectNode notDsl = filesArgument(Map.of(MINE + "/README.md", "x"));
        assertThrows(McpToolException.class, () -> validateDslTool.call(principal(MINE), notDsl));
    }

    @Test
    void 한번에_보낼_수_있는_파일_수를_넘으면_거부한다() {
        ObjectNode arguments = MAPPER.createObjectNode();
        var deleted = arguments.putArray("deletedPaths");
        for(int i = 0; i <= MAX_FILES; i++) {
            deleted.add(MINE + "/workflow/workflow/W" + i + ".json");
        }
        McpToolException e = assertThrows(McpToolException.class, () -> validateDslTool.call(principal(MINE), arguments));
        assertTrue(e.getMessage().contains(String.valueOf(MAX_FILES)), e.getMessage());
    }

    @Test
    void 메타데이터는_자기_애플리케이션_것만_보인다() {
        importExample("rest-detail", OTHER);

        String theirs = listMetadataTool.call(principal(OTHER), MAPPER.createObjectNode()).text();
        assertTrue(theirs.contains("`EMP_DETAIL`"), theirs);

        String mine = listMetadataTool.call(principal(MINE), MAPPER.createObjectNode()).text();
        assertFalse(mine.contains("EMP_DETAIL"), mine);

        ObjectNode arguments = MAPPER.createObjectNode().put("kind", "Workflow").put("id", "EMP_DETAIL");
        assertThrows(McpToolException.class, () -> getMetadataTool.call(principal(MINE), arguments));
        assertTrue(getMetadataTool.call(principal(OTHER), arguments).text().contains("\"workflowCode\" : \"EMP_DETAIL\"")
                || getMetadataTool.call(principal(OTHER), arguments).text().contains("\"workflowCode\": \"EMP_DETAIL\""));
    }

    @Test
    void 데이터소스_목록은_자기_애플리케이션_것만_이름만() {
        importExample("rest-detail", OTHER);

        String theirs = listDatasourcesTool.call(principal(OTHER), MAPPER.createObjectNode()).text();
        assertTrue(theirs.contains("`MAIN_DB`"), theirs);
        assertFalse(theirs.contains("jdbc:"), theirs);

        String mine = listDatasourcesTool.call(principal(MINE), MAPPER.createObjectNode()).text();
        assertFalse(mine.contains("MAIN_DB"), mine);
    }

    @Test
    void 데이터소스_접속정보는_가린다() {
        importExample("rest-detail", OTHER);

        ObjectNode arguments = MAPPER.createObjectNode().put("kind", "Database").put("id", "MAIN_DB");
        String text = getMetadataTool.call(principal(OTHER), arguments).text();
        assertFalse(text.contains("jdbc:"), text);
        assertFalse(text.contains("\"example\""), text);
        assertTrue(text.contains("MCP 에서는 보여주지 않음"), text);
    }

    @Test
    void 다른_애플리케이션의_스케줄러_작업코드_충돌은_그_애플리케이션을_알려주지_않는다() {
        String job = """
                {"kind":"SchedulerJob","version":1,"jobCode":"SHARED_JOB","jobName":"x","cronExpression":"0 0 1 * * ?","description":null,"enabled":false,
                 "workflows":[{"workflowCode":"EMP_DETAIL","orderNum":1,"requestMessage":null}]}
                """;
        Map<String, String> remote = new TreeMap<>(guideContent.examples().get("rest-detail").files());
        remote.put("scheduler/SHARED_JOB.json", job);
        dslImporter.apply(OTHER, DslImportPlanner.plan(OTHER, new TreeMap<>(), remote, true).changes());
        entityManager.flush();
        entityManager.clear();

        Map<String, String> files = new TreeMap<>(exampleFiles("rest-detail", MINE));
        files.put(MINE + "/scheduler/SHARED_JOB.json", job);
        String text = validateDslTool.call(principal(MINE), filesArgument(files)).text();
        assertTrue(text.contains("SHARED_JOB"), text);
        assertFalse(text.contains(OTHER), text);
    }
}
