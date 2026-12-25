package com.prometis.appbuilder.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.app.executor.script.ScriptEngine;
import com.prometis.appbuilder.app.node.ConditionEvaluator;
import com.prometis.appbuilder.app.node.NodeConfig;
import com.prometis.appbuilder.app.node.executor.CodeExecutor;
import com.prometis.appbuilder.app.restapi.RestApiService;
import com.prometis.appbuilder.app.view.ViewSourceStorage;
import com.prometis.appbuilder.app.workflow.WorkflowProperties;
import com.prometis.appbuilder.app.workflow.log.WorkflowExecutionLogRepository;
import com.prometis.appbuilder.app.workflow.log.WorkflowNodeExecutionLogRepository;
import com.prometis.appbuilder.console.app.deploy.dsl.*;
import com.prometis.appbuilder.mcp.guide.McpGuideContent;
import com.prometis.appbuilder.mcp.preview.McpViewPreview;
import com.prometis.appbuilder.mcp.preview.McpViewPreviewRepository;
import com.prometis.appbuilder.mcp.preview.ViewPreview;
import com.prometis.appbuilder.mcp.preview.ViewPreviewService;
import com.prometis.appbuilder.mcp.preview.ViewPreviewStore;
import com.prometis.appbuilder.mcp.simulate.WorkflowSimulator;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MCP 2단계 도구: 워크플로우 시뮬레이션, 노드 테스트, 화면 미리보기.
 * 바깥 노드는 부르지 않고, 실행 로그와 정의를 남기지 않고, 다른 애플리케이션을 보지 않는지 본다.
 */
@DataJpaTest
@Import({DslExporter.class, DslValidator.class, DslImporter.class, ViewSourceStorage.class, RestApiService.class,
        McpGuideContent.class, DslCheckService.class, NodeConfig.class, CodeExecutor.class, ConditionEvaluator.class,
        WorkflowSimulator.class, SimulateWorkflowTool.class, TestConditionTool.class, TestScriptTool.class, TestMergeTool.class,
        ViewPreviewStore.class, ViewPreviewService.class, PreviewViewTool.class, McpSimulationToolsTest.Config.class})
class McpSimulationToolsTest {
    private static final String MINE = "mine";
    private static final String OTHER = "other";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_LOOP = 3;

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
            return new McpProperties(null, null, null, null, null, null, null, null, null, null);
        }

        @Bean
        WorkflowProperties workflowProperties() {
            return new WorkflowProperties(null, null, MAX_LOOP, null);
        }

        @Bean
        ScriptEngine scriptEngine() {
            return new ScriptEngine();
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Autowired private McpGuideContent guideContent;
    @Autowired private DslExporter dslExporter;
    @Autowired private DslImporter dslImporter;
    @Autowired private SimulateWorkflowTool simulateTool;
    @Autowired private TestConditionTool conditionTool;
    @Autowired private TestScriptTool scriptTool;
    @Autowired private TestMergeTool mergeTool;
    @Autowired private PreviewViewTool previewTool;
    @Autowired private ViewPreviewStore previewStore;
    @Autowired private McpViewPreviewRepository previewRepository;
    @Autowired private WorkflowExecutionLogRepository executionLogRepository;
    @Autowired private WorkflowNodeExecutionLogRepository nodeExecutionLogRepository;
    @Autowired private EntityManager entityManager;

    private static McpPrincipal principal(String applicationId) {
        return new McpPrincipal(1L, applicationId, 1L, EnumSet.allOf(McpScope.class));
    }

    private Map<String, String> exampleFiles(String pattern, String applicationId) {
        Map<String, String> files = new TreeMap<>();
        guideContent.examples().get(pattern).files().forEach((path, content) -> files.put(applicationId + "/" + path, content));
        return files;
    }

    private void importExample(String pattern, String applicationId) {
        Map<String, String> remote = new TreeMap<>(guideContent.examples().get(pattern).files());
        dslImporter.apply(applicationId, DslImportPlanner.plan(applicationId, new TreeMap<>(), remote, true).changes());
        entityManager.flush();
        entityManager.clear();
    }

    private static ObjectNode arguments(Map<String, String> files) {
        ObjectNode arguments = MAPPER.createObjectNode();
        ObjectNode node = arguments.putObject("files");
        files.forEach(node::put);
        return arguments;
    }

    private static String node(String nodeId, String type, String functionName, String in, String inType, String out, String outType) {
        return """
                {"nodeId": "%s", "functionType": "%s", "functionName": "%s", "errorResolveType": null, "orderNum": 1, "isLogging": null,
                 "requestMessageId": %s, "responseMessageId": %s, "requestMessageType": "%s", "responseMessageType": "%s",
                 "positionX": 0, "positionY": 0}
                """.formatted(nodeId, type, functionName, quoted(in), quoted(out), inType, outType);
    }

    private static String edge(String source, String target, String branchType) {
        return """
                {"sourceNodeId": "%s", "targetNodeId": "%s", "branchType": "%s", "branchId": null, "orderNum": 1}
                """.formatted(source, target, branchType);
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String workflow(String code, List<String> nodes, List<String> edges) {
        return """
                {"kind": "Workflow", "version": 1, "workflowCode": "%s", "displayName": "%s", "note": null, "useAuthValidation": false,
                 "permissions": [], "ipGroups": [], "domains": [],
                 "nodes": [%s], "edges": [%s], "conditions": [], "errorResponses": []}
                """.formatted(code, code, String.join(",", nodes), String.join(",", edges));
    }

    // 반복 노드로 행마다 코드 노드(double)를 실행하는 초안
    private static Map<String, String> loopDraft(String applicationId) {
        Map<String, String> files = new TreeMap<>();
        files.put(applicationId + "/workflow/workflow/W_LOOP.json", workflow("W_LOOP",
                List.of(node("l1", "LOOP", "", "rows", "SELECT", "row", "SELECT"),
                        node("k1", "CODE", "double", "row", "SELECT", "doubled", "SELECT")),
                List.of(edge("l1", "k1", "EACH"), edge("k1", "l1", "DEFAULT"))));
        files.put(applicationId + "/workflow/code/double/metadata.json",
                "{\"kind\": \"CodeFunction\", \"version\": 1, \"codeName\": \"double\", \"displayName\": \"두 배\"}");
        files.put(applicationId + "/workflow/code/double/script.js", "return params.map(r => ({ v: r.v * 2 }));");
        return files;
    }

    @Test
    void 시뮬레이션은_mock_으로_조건_가지를_탄다() {
        ObjectNode found = arguments(exampleFiles("rest-detail", MINE));
        found.put("workflowCode", "EMP_DETAIL");
        found.putObject("request").putArray("detailParam").addObject().put("empNo", "1001");
        found.putObject("mocks").putArray("SQL:EMP_DETAIL").addObject().put("EMP_NO", "1001").put("EMP_NAME", "홍길동");

        String ok = simulateTool.call(principal(MINE), found).text();
        assertTrue(ok.startsWith("# 시뮬레이션: `EMP_DETAIL` → SUCCESS"), ok);
        assertTrue(ok.contains("홍길동"), ok);
        assertTrue(ok.contains("\"branch\":\"if\""), ok);
        assertFalse(ok.contains("mock 없이 실행된 노드"), ok);

        ObjectNode missing = arguments(exampleFiles("rest-detail", MINE));
        missing.put("workflowCode", "EMP_DETAIL");
        missing.putObject("request").putArray("detailParam").addObject().put("empNo", "9999");

        String notFound = simulateTool.call(principal(MINE), missing).text();
        assertTrue(notFound.contains("404 E-EMP-404"), notFound);
        assertTrue(notFound.contains("■ STOPPED `e1`"), notFound);
        assertTrue(notFound.contains("`SQL:EMP_DETAIL` 입력: [{\"empNo\":\"9999\"}]"), notFound);
    }

    @Test
    void 시뮬레이션은_로그와_정의를_남기지_않는다() {
        importExample("rest-detail", MINE);
        List<DslFile> before = dslExporter.export(MINE);

        // 초안 없이 이 애플리케이션 정의만으로도 돌린다
        ObjectNode arguments = MAPPER.createObjectNode().put("workflowCode", "EMP_DETAIL");
        String text = simulateTool.call(principal(MINE), arguments).text();
        assertTrue(text.contains("E-EMP-404"), text);

        ObjectNode draft = arguments(loopDraft(MINE));
        draft.put("workflowCode", "W_LOOP");
        draft.putObject("request").putArray("rows").addObject().put("v", 1);
        simulateTool.call(principal(MINE), draft);

        entityManager.flush();
        entityManager.clear();
        assertEquals(0, executionLogRepository.count());
        assertEquals(0, nodeExecutionLogRepository.count());
        assertEquals(before, dslExporter.export(MINE));
    }

    @Test
    void 코드_노드는_초안_스크립트로_반복_실행된다() {
        ObjectNode arguments = arguments(loopDraft(MINE));
        arguments.put("workflowCode", "W_LOOP");
        var rows = arguments.putObject("request").putArray("rows");
        rows.addObject().put("v", 1);
        rows.addObject().put("v", 2);

        String text = simulateTool.call(principal(MINE), arguments).text();
        assertTrue(text.contains("→ SUCCESS"), text);
        assertTrue(text.contains("\"v\":2") && text.contains("\"v\":4"), text);
        assertTrue(text.contains("[반복 행 2]"), text);
    }

    @Test
    void 시뮬레이션도_반복_한도를_지킨다() {
        ObjectNode arguments = arguments(loopDraft(MINE));
        arguments.put("workflowCode", "W_LOOP");
        var rows = arguments.putObject("request").putArray("rows");
        for(int i = 0; i <= MAX_LOOP; i++) {
            rows.addObject().put("v", i);
        }
        String text = simulateTool.call(principal(MINE), arguments).text();
        assertTrue(text.contains("E-WORKFLOW-018"), text);
    }

    @Test
    void 다른_애플리케이션의_워크플로우는_부를_수_없다() {
        importExample("rest-detail", OTHER);

        Map<String, String> files = new TreeMap<>();
        files.put(MINE + "/workflow/workflow/CALLER.json", workflow("CALLER",
                List.of(node("w1", "WORKFLOW", "EMP_DETAIL", null, "ALL", null, "ALL")), List.of()));
        ObjectNode arguments = arguments(files);
        arguments.put("workflowCode", "CALLER");

        String text = simulateTool.call(principal(MINE), arguments).text();
        assertTrue(text.startsWith("# 시뮬레이션 안 함"), text);

        ObjectNode direct = MAPPER.createObjectNode().put("workflowCode", "EMP_DETAIL");
        assertThrows(McpToolException.class, () -> simulateTool.call(principal(MINE), direct));
    }

    @Test
    void mocks_형식이_틀리면_알려준다() {
        ObjectNode arguments = arguments(exampleFiles("rest-detail", MINE));
        arguments.put("workflowCode", "EMP_DETAIL");
        arguments.putObject("mocks").put("SQL:EMP_DETAIL", "x");
        assertThrows(McpToolException.class, () -> simulateTool.call(principal(MINE), arguments));

        ObjectNode notExternal = arguments(exampleFiles("rest-detail", MINE));
        notExternal.put("workflowCode", "EMP_DETAIL");
        notExternal.putObject("mocks").putArray("CODE:x");
        assertThrows(McpToolException.class, () -> simulateTool.call(principal(MINE), notExternal));
    }

    @Test
    void 노드_테스트_도구() {
        ObjectNode condition = MAPPER.createObjectNode().put("expression", "params.length > 0 && params[0].age >= 20");
        condition.putArray("params").addObject().put("age", 30);
        assertTrue(conditionTool.call(principal(MINE), condition).text().contains("**true**"));
        assertTrue(conditionTool.call(principal(MINE), MAPPER.createObjectNode().put("expression", "params[0].age >= 20")).text().contains("**오류**"));

        ObjectNode script = MAPPER.createObjectNode().put("script", "return { total: [{ n: params.a.length }] };")
                .put("inType", "ALL").put("outType", "ALL");
        script.putObject("params").putArray("a").addObject().put("x", 1);
        String scriptText = scriptTool.call(principal(MINE), script).text();
        assertTrue(scriptText.contains("**성공**") && scriptText.contains("\"total\""), scriptText);
        assertTrue(scriptTool.call(principal(MINE), MAPPER.createObjectNode().put("script", "throw new Error('boom')")).text().contains("boom"));

        ObjectNode merge = MAPPER.createObjectNode();
        ObjectNode settings = merge.putObject("settings").put("mode", "MATCHING_FIELDS").put("combineStrategy", "MATCHING_ONLY")
                .put("multipleMatches", "ALL");
        settings.putArray("matchFields").addObject().put("input1Field", "id").put("input2Field", "id");
        merge.putArray("input1").addObject().put("id", 1).put("a", "x");
        merge.putArray("input2").addObject().put("id", 1).put("b", "y");
        String mergeText = mergeTool.call(principal(MINE), merge).text();
        assertTrue(mergeText.startsWith("결과: 1행"), mergeText);
        assertTrue(mergeText.contains("\"b\":\"y\""), mergeText);
    }

    private static String tokenOf(String text) {
        Matcher matcher = Pattern.compile("/mcp/preview/([A-Za-z0-9_-]+)").matcher(text);
        assertTrue(matcher.find(), text);
        return matcher.group(1);
    }

    @Test
    void 화면_미리보기는_초안으로_만들고_한번만_열린다() {
        ObjectNode arguments = arguments(exampleFiles("list-search", MINE));
        arguments.put("objectCode", "EMP_VIEW");
        String text = previewTool.call(principal(MINE), arguments).text();
        assertTrue(text.startsWith("# 미리보기 (VIEW_BUILDER)"), text);
        assertTrue(text.contains("EMP_LIST"), text);

        String token = tokenOf(text);
        assertTrue(previewStore.definition(token).isEmpty(), "열기 전에는 정의를 주지 않는다");
        ViewPreview preview = previewStore.open(token).orElseThrow();
        assertTrue(previewStore.open(token).isEmpty(), "두 번째 열기");

        Map<String, Object> definition = preview.draft().definition();
        assertEquals(4, ((List<?>) definition.get("viewActions")).size());
        assertEquals(2, ((List<?>) ((Map<?, ?>) definition.get("codeMap")).get("USE_YN")).size());
        assertTrue(previewStore.definition(token).isPresent());

        // 저장하지 않았다
        entityManager.clear();
        assertTrue(dslExporter.export(MINE).isEmpty());
    }

    @Test
    void 다른_애플리케이션의_화면은_미리볼_수_없다() {
        importExample("list-search", OTHER);
        ObjectNode arguments = MAPPER.createObjectNode().put("objectCode", "EMP_VIEW");
        assertThrows(McpToolException.class, () -> previewTool.call(principal(MINE), arguments));
        assertTrue(previewTool.call(principal(OTHER), arguments).text().startsWith("# 미리보기"));
    }

    // 미리보기는 DB 에 있으므로 다른 서버(영속성 컨텍스트가 빈 상태)에서도 열리고, 토큰은 해시로만 남는다
    @Test
    void 미리보기는_DB_에_해시로_남고_어느_서버에서나_한번만_열린다() {
        ObjectNode arguments = arguments(exampleFiles("list-search", MINE));
        arguments.put("objectCode", "EMP_VIEW");
        arguments.putObject("workflowResponses").putObject("EMP_LIST").putArray("empList").addObject().put("EMP_NAME", "홍길동");
        String token = tokenOf(previewTool.call(principal(MINE), arguments).text());

        entityManager.clear();
        McpViewPreview row = previewRepository.findAll().stream()
                .filter(preview -> preview.getObjectCode().equals("EMP_VIEW") && preview.getOpenedAt() == null)
                .findFirst().orElseThrow();
        assertNotEquals(token, row.getTokenHash());
        assertEquals(64, row.getTokenHash().length());
        assertTrue(previewRepository.findAll().stream().noneMatch(preview -> token.equals(preview.getTokenHash())));

        ViewPreview opened = previewStore.open(token).orElseThrow();
        assertEquals(MINE, opened.draft().applicationId());
        assertTrue(opened.draft().workflowResponses().toString().contains("홍길동"));
        entityManager.clear();
        assertTrue(previewStore.open(token).isEmpty());
        assertTrue(previewStore.open("../" + token).isEmpty());
    }

    @Test
    void 지난_미리보기는_열리지_않고_지워진다() {
        java.time.LocalDateTime past = java.time.LocalDateTime.now().minusMinutes(1);
        previewRepository.saveAndFlush(McpViewPreview.builder()
                .tokenHash("0".repeat(64)).applicationId(MINE).objectCode("OLD").objectType("FILE").source("<p>old</p>")
                .workflowResponses("{}").createdAt(past.minusMinutes(10)).expiresAt(past).build());

        assertEquals(0, previewRepository.markOpened("0".repeat(64), java.time.LocalDateTime.now()));
        assertTrue(previewStore.deleteExpired() >= 1);
        assertTrue(previewRepository.findByTokenHash("0".repeat(64)).isEmpty());
    }
}
