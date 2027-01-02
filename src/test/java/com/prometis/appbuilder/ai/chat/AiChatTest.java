package com.prometis.appbuilder.ai.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.ai.llm.SseServer;
import com.prometis.appbuilder.ai.setting.AiSettingRepository;
import com.prometis.appbuilder.app.security.appuser.AppUser;
import com.prometis.appbuilder.app.security.appuser.AppUserRepository;
import com.prometis.appbuilder.app.view.ViewObjectRepository;
import com.prometis.appbuilder.app.view.code.ObjectType;
import com.prometis.appbuilder.app.view.domain.ViewObject;
import com.prometis.appbuilder.console.app.deploy.dsl.*;
import com.prometis.appbuilder.mcp.guide.McpGuideContent;
import com.prometis.appbuilder.platform.application.ApplicationRepository;
import com.prometis.appbuilder.platform.application.Application;
import com.prometis.appbuilder.platform.user.User;
import com.prometis.appbuilder.platform.user.UserRepository;
import com.prometis.appbuilder.security.token.JwtProvider;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * 화면빌더 AI Chat 을 콘솔 API 부터 DB 까지 본다. 모델만 가짜 서버(OpenAI 형식)로 바꾼다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ai-chat;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class AiChatTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final SseServer LLM = new SseServer();
    private static final String VIEW = "EMP_VIEW";

    @TempDir
    static Path viewRoot;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("platform.view.root-path", () -> viewRoot.toString());
        registry.add("platform.ai.openai-base-url", LLM::url);
    }

    @AfterAll
    static void closeServer() {
        LLM.close();
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtProvider jwtProvider;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private ViewObjectRepository viewObjectRepository;
    @Autowired private AiSettingRepository settingRepository;
    @Autowired private AiConversationCleaner cleaner;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @Autowired private DslExporter dslExporter;
    @Autowired private DslImporter dslImporter;
    @Autowired private McpGuideContent guideContent;

    private String app;
    private Cookie admin;

    @BeforeEach
    void setUp() throws Exception {
        LLM.requests.clear();
        LLM.responses.clear();
        app = "app-" + UUID.randomUUID().toString().substring(0, 8);
        applicationRepository.save(Application.builder().applicationId(app).name(app).status("ACTIVE").build());
        admin = member(AppUser.AUTHORITY_APPLICATION_ADMIN);
        viewObjectRepository.save(ViewObject.builder().applicationId(app).objectCode(VIEW).objectName("사원").type(ObjectType.VIEW_BUILDER).build());

        Map<String, String> datasource = new TreeMap<>();
        example().forEach((path, content) -> {
            if(path.startsWith("datasource/")) datasource.put(path, content);
        });
        dslImporter.apply(app, DslImportPlanner.plan(app, Map.of(), datasource, true).changes());
        call(put(api("/setting")), Map.of("provider", "OPENAI", "model", "gpt-x", "apiKey", "secret-key-0123456789"), 200);
    }

    private Cookie member(String authority) {
        String name = UUID.randomUUID().toString();
        User user = userRepository.save(User.builder().loginId(name).userName(name).password("x").email(name + "@example.com").build());
        appUserRepository.save(AppUser.builder().applicationId(app).userId(user.getId()).authority(authority).build());
        return new Cookie("accessToken", jwtProvider.generateAccessToken(user.getId()));
    }

    private Map<String, String> example() {
        return guideContent.examples().get("list-search").files();
    }

    private String api(String path) {
        return "/" + app + "/console/api/ai" + path;
    }

    private JsonNode call(MockHttpServletRequestBuilder request, Object body, int status) throws Exception {
        if(body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body));
        }
        var response = mockMvc.perform(request.cookie(admin)).andReturn().getResponse();
        String text = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(status, response.getStatus(), text);
        return text.isEmpty() ? null : MAPPER.readTree(text);
    }

    private JsonNode state() throws Exception {
        return call(get(api("/chat")).param("objectCode", VIEW), null, 200);
    }

    private void send(String message) throws Exception {
        call(post(api("/chat")), Map.of("objectCode", VIEW, "message", message), 200);
    }

    private JsonNode await() throws Exception {
        for(int i = 0; i < 300; i++) {
            JsonNode state = state();
            if(!state.path("running").asBoolean()) {
                return state;
            }
            Thread.sleep(100);
        }
        return fail("답이 끝나지 않았다");
    }

    private static JsonNode last(JsonNode state) {
        return state.path("messages").path(state.path("messages").size() - 1);
    }

    private static SseServer.Response text(String text) {
        return completed(MAPPER.createObjectNode().put("type", "message").put("role", "assistant")
                .set("content", MAPPER.createArrayNode().add(MAPPER.createObjectNode().put("type", "output_text").put("text", text))));
    }

    private static SseServer.Response tool(String name, Object arguments) {
        try {
            return completed(MAPPER.createObjectNode().put("type", "function_call").put("call_id", "c-" + UUID.randomUUID())
                    .put("name", name).put("arguments", MAPPER.writeValueAsString(arguments)));
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static SseServer.Response completed(JsonNode item) {
        ObjectNode event = MAPPER.createObjectNode().put("type", "response.completed");
        event.putObject("response").put("status", "completed").set("output", MAPPER.createArrayNode().add(item));
        return SseServer.sse(event.toString());
    }

    private static Map<String, Object> files(Map<String, String> contents) {
        List<Map<String, String>> files = new ArrayList<>();
        contents.forEach((path, content) -> files.add(Map.of("path", path, "content", content)));
        return Map.of("files", files);
    }

    // 모델이 마지막으로 받은 도구 결과
    private static String toolOutput(int request) {
        ArrayNode input = (ArrayNode) LLM.requests.get(request).path("input");
        return input.get(input.size() - 1).path("output").asText();
    }

    private Map<String, String> exampleWithoutDatasource() {
        Map<String, String> files = new TreeMap<>(example());
        files.keySet().removeIf(path -> path.startsWith("datasource/"));
        return files;
    }

    private Set<String> savedPaths() {
        Set<String> paths = new TreeSet<>();
        dslExporter.export(app).forEach(file -> paths.add(file.path().substring(app.length() + 1)));
        return paths;
    }

    @Test
    void 초안을_만들고_적용할_때만_저장된다() throws Exception {
        LLM.responses.add(body -> tool("write_files", files(exampleWithoutDatasource())));
        LLM.responses.add(body -> tool("provide_sql_script", Map.of("title", "사원 테이블", "type", "DDL", "datasource", "MAIN_DB", "sql", "CREATE TABLE emp (id INT PRIMARY KEY);")));
        LLM.responses.add(body -> tool("simulate_workflow", Map.of("workflowCode", "EMP_LIST")));
        LLM.responses.add(body -> tool("validate_draft", Map.of()));
        LLM.responses.add(body -> text("사원 목록 화면을 만들었습니다."));
        Set<String> before = savedPaths();

        send("사원 목록 화면 만들어줘");
        JsonNode state = await();

        JsonNode answer = last(state);
        assertEquals("DONE", answer.path("status").asText(), state.toPrettyString());
        assertEquals("사원 목록 화면을 만들었습니다.", answer.path("content").asText());
        assertEquals(4, answer.path("steps").size());
        answer.path("steps").forEach(step -> assertEquals("DONE", step.path("result").asText(), LLM.requests.toString()));
        assertEquals("DDL", answer.path("scripts").path(0).path("type").asText());
        assertFalse(answer.path("scripts").path(0).path("destructive").asBoolean());
        assertTrue(toolOutput(4).startsWith("검증 통과"), toolOutput(4));
        assertEquals(0, state.path("draft").path("errorCount").asInt(), state.path("draft").path("issues").toString());
        assertEquals(before, savedPaths(), "적용하기 전에는 저장되지 않는다");

        assertTrue(call(post(api("/draft/preview")), Map.of("objectCode", VIEW), 200).path("url").asText().startsWith("/mcp/preview/"));
        call(post(api("/draft/apply")), Map.of("objectCode", VIEW, "version", "old"), 409);
        assertEquals(before, savedPaths());

        JsonNode applied = call(post(api("/draft/apply")), Map.of("objectCode", VIEW, "version", state.path("draft").path("version").asText()), 200);
        assertTrue(applied.path("created").asInt() > 0);
        assertEquals(1, applied.path("updated").asInt());
        assertEquals(new TreeSet<>(example().keySet()), savedPaths());
        JsonNode after = state();
        assertFalse(after.has("draft"));
        assertEquals("EVENT", last(after).path("role").asText());

        // 다음 질문에는 지난 대화와 전달한 SQL, 적용한 일이 함께 간다
        LLM.responses.add(body -> text("네"));
        send("고마워");
        await();
        String input = LLM.requests.get(5).path("input").toString();
        assertTrue(input.contains("CREATE TABLE emp"));
        assertTrue(input.contains("초안을 적용했습니다"));
        assertFalse(LLM.requests.toString().contains("secret-key"));
    }

    @Test
    void 오류가_남으면_고치게_하고_그래도_남으면_적용을_막는다() throws Exception {
        String path = "workflow/workflow/EMP_LIST.json";
        LLM.responses.add(body -> tool("write_files", files(Map.of(path, example().get(path)))));
        for(int i = 0; i < 3; i++) {
            LLM.responses.add(body -> text("다 했습니다"));
        }

        send("워크플로우만 만들어줘");
        JsonNode state = await();

        assertEquals(4, LLM.requests.size());
        assertTrue(LLM.requests.get(3).path("input").toString().contains("[자동 검증]"));
        assertTrue(state.path("draft").path("errorCount").asInt() > 0);
        JsonNode error = call(post(api("/draft/apply")), Map.of("objectCode", VIEW, "version", state.path("draft").path("version").asText(), "force", true), 400);
        assertTrue(error.path("message").asText().contains("오류"));
        assertFalse(savedPaths().contains(path));
    }

    @Test
    void 데이터소스와_저장된_메타데이터_삭제는_도구에서_막고_접속정보는_읽히지_않는다() throws Exception {
        String datasource = "datasource/database/MAIN_DB.json";
        String view = "view/view-object/" + VIEW + "/metadata.json";
        LLM.responses.add(body -> tool("write_files", files(Map.of(datasource, "{}"))));
        LLM.responses.add(body -> tool("write_files", files(Map.of("../x.json", "{}"))));
        LLM.responses.add(body -> tool("delete_files", Map.of("paths", List.of(view))));
        LLM.responses.add(body -> tool("read_files", Map.of("paths", List.of(datasource, app + "/" + view))));
        LLM.responses.add(body -> tool("write_files", Map.of()));
        LLM.responses.add(body -> text("할 수 없습니다"));

        send("데이터소스를 바꿔줘");
        JsonNode state = await();

        assertEquals("DONE", last(state).path("status").asText());
        assertFalse(state.has("draft"));
        assertTrue(toolOutput(1).startsWith("ERROR"), toolOutput(1));
        assertTrue(toolOutput(2).startsWith("ERROR"), toolOutput(2));
        assertTrue(toolOutput(3).contains("지울 수 없습니다"), toolOutput(3));
        assertTrue(toolOutput(4).contains("(없음)") && toolOutput(4).contains("사원"), toolOutput(4));
        assertTrue(toolOutput(5).contains("필수 인자 'files'"), toolOutput(5));
    }

    @Test
    void 초안을_만든_뒤_저장된_내용이_바뀌면_확인해야_덮어쓴다() throws Exception {
        String path = "view/view-object/" + VIEW + "/metadata.json";
        LLM.responses.add(body -> tool("edit_file", Map.of("path", path, "old_text", "\"사원\"", "new_text", "\"사원 관리\"")));
        LLM.responses.add(body -> text("이름을 바꿨습니다"));
        send("이름을 사원 관리로");
        String version = await().path("draft").path("version").asText();

        ViewObject view = viewObjectRepository.findByApplicationIdAndObjectCode(app, VIEW).orElseThrow();
        view.update("직원", false, false, false);
        viewObjectRepository.save(view);

        assertEquals(path, state().path("draft").path("conflicts").path(0).asText());
        call(post(api("/draft/apply")), Map.of("objectCode", VIEW, "version", version), 409);
        call(post(api("/draft/apply")), Map.of("objectCode", VIEW, "version", version, "force", true), 200);
        assertEquals("사원 관리", viewObjectRepository.findByApplicationIdAndObjectCode(app, VIEW).orElseThrow().getObjectName());
    }

    @Test
    void 답하는_동안에는_하나만_받고_중지할_수_있다() throws Exception {
        CountDownLatch called = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        LLM.responses.add(body -> {
            called.countDown();
            try {
                release.await(20, TimeUnit.SECONDS);
            }
            catch (InterruptedException ignored) {
            }
            return text("늦은 답");
        });
        send("첫 질문");
        assertTrue(called.await(10, TimeUnit.SECONDS));

        call(post(api("/chat")), Map.of("objectCode", VIEW, "message", "둘째 질문"), 409);
        call(delete(api("/chat")).param("objectCode", VIEW), null, 409);
        call(post(api("/chat/cancel")), Map.of("objectCode", VIEW), 200);
        JsonNode state = await();
        release.countDown();

        assertEquals("CANCELED", last(state).path("status").asText());
        call(delete(api("/chat")).param("objectCode", VIEW), null, 200);
        assertEquals(0, state().path("messages").size());
    }

    @Test
    void 키가_틀리면_이유를_알려준다() throws Exception {
        LLM.responses.add(body -> SseServer.json(401, "{\"error\":{\"message\":\"bad key\"}}"));
        send("안녕");
        JsonNode answer = last(await());
        assertEquals("FAILED", answer.path("status").asText());
        assertTrue(answer.path("errorMessage").asText().contains("API 키가 올바르지 않습니다"));
    }

    @Test
    void 설정은_관리자만_바꾸고_키는_돌려주지_않으며_대화는_사용자마다_따로다() throws Exception {
        String setting = call(get(api("/setting")), null, 200).toString();
        assertFalse(setting.contains("0123456789"));
        assertFalse(settingRepository.findByApplicationId(app).orElseThrow().getEncryptedApiKey().contains("secret"));

        // 키를 비우면 저장된 키를 쓰지만 업체를 바꾸면 새 키가 있어야 한다
        call(put(api("/setting")), Map.of("provider", "OPENAI", "model", "gpt-y", "apiKey", ""), 200);
        call(put(api("/setting")), Map.of("provider", "GEMINI", "model", "gemini-x", "apiKey", ""), 400);

        LLM.responses.add(body -> text("비밀 답"));
        send("비밀 질문");
        await();
        Cookie first = admin;
        admin = member(AppUser.AUTHORITY_APPLICATION_ADMIN);
        assertFalse(state().toString().contains("비밀"));
        admin = member(AppUser.AUTHORITY_APPLICATION_USER);
        // 콘솔 필터가 로그인 화면으로 돌려보낸다
        int status = mockMvc.perform(put(api("/setting")).cookie(admin).contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus();
        assertEquals(302, status);
        assertEquals("gpt-y", settingRepository.findByApplicationId(app).orElseThrow().getModel());
        admin = first;
        call(delete(api("/setting")), null, 200);
        call(post(api("/chat")), Map.of("objectCode", VIEW, "message", "안녕"), 400);
    }

    // 카드 본문(card-body)을 빼먹어 폼이 버튼 영역으로 가는 화면
    private static String brokenView(String title) {
        return """
                {"kind": "ViewObject", "version": 1, "objectCode": "EMP_VIEW", "objectName": "%s", "type": "VIEW_BUILDER",
                 "useAuthValidation": true, "usePermissionValidation": false, "useToolbar": false, "codes": [],
                 "content": [{"type": "row", "id": "row1", "children": [
                   {"type": "card", "id": "card1", "size": "col-12", "title": "입력", "useCardHeader": true, "children": [
                     {"type": "form", "id": "form1", "dataProvider": "emp", "children": []}]}]}]}
                """.formatted(title);
    }

    @Test
    void 저장된_화면이_깨져_있어도_고쳐_쓸_때_구조_오류를_알려준다() throws Exception {
        String path = "view/view-object/" + VIEW + "/metadata.json";
        dslImporter.apply(app, DslImportPlanner.plan(app, Map.of(), Map.of(path, brokenView("사원")), true).changes());
        String fixed = brokenView("사원 관리").replace("{\"type\": \"form\"", "{\"type\": \"card-body\", \"id\": \"body1\", \"children\": [{\"type\": \"form\"")
                .replace("\"children\": []}]}]}]}", "\"children\": []}]}]}]}]}");

        LLM.responses.add(body -> tool("write_files", files(Map.of(path, brokenView("사원 관리")))));
        LLM.responses.add(body -> text("이름을 바꿨습니다."));
        LLM.responses.add(body -> tool("write_files", files(Map.of(path, fixed))));
        LLM.responses.add(body -> text("카드 본문을 만들어 폼을 옮겼습니다."));
        send("화면 이름을 바꿔줘");
        JsonNode state = await();

        assertEquals(4, LLM.requests.size());
        assertTrue(LLM.requests.get(0).path("input").toString().contains("지금 화면의 구조 오류"));
        assertTrue(toolOutput(1).contains("card-body"), toolOutput(1));
        assertTrue(LLM.requests.get(2).path("input").toString().contains("[자동 검증]"));
        assertFalse(toolOutput(3).contains("ERROR"), toolOutput(3));
        assertEquals(0, state.path("draft").path("errorCount").asInt(), state.path("draft").toString());
        call(post(api("/draft/apply")), Map.of("objectCode", VIEW, "version", state.path("draft").path("version").asText()), 200);
    }

    @Test
    void 초안_없이_적용하라고_하면_한_번_바로잡게_한다() throws Exception {
        LLM.responses.add(body -> text("화면을 만들었습니다. [적용] 을 눌러주세요."));
        LLM.responses.add(body -> text("바꿀 것이 없습니다."));
        send("화면 만들어줘");
        JsonNode state = await();
        assertEquals(2, LLM.requests.size());
        assertTrue(LLM.requests.get(1).path("input").toString().contains("[자동 확인]"));
        assertEquals("바꿀 것이 없습니다.", last(state).path("content").asText());
        assertFalse(state.has("draft"));

        // 되풀이하지 않는다
        LLM.responses.add(body -> text("적용하세요"));
        LLM.responses.add(body -> text("적용하세요"));
        send("다시");
        await();
        assertEquals(4, LLM.requests.size());

        // 그냥 답한 것은 다시 묻지 않는다
        LLM.responses.add(body -> text("사원 목록을 보여주는 화면입니다."));
        send("이 화면이 뭐야?");
        await();
        assertEquals(5, LLM.requests.size());
    }

    private JsonNode attach(String fileName, String content, int status) throws Exception {
        var response = mockMvc.perform(multipart(api("/chat/documents"))
                .file(new org.springframework.mock.web.MockMultipartFile("file", fileName, null, content.getBytes(StandardCharsets.UTF_8)))
                .param("objectCode", VIEW).cookie(admin)).andReturn().getResponse();
        String text = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(status, response.getStatus(), text);
        return MAPPER.readTree(text);
    }

    private static String question(int request) {
        ArrayNode input = (ArrayNode) LLM.requests.get(request).path("input");
        return input.get(input.size() - 1).toString();
    }

    private int documentCount() {
        return jdbcTemplate.queryForObject("select count(*) from ai_document where application_id = ?", Integer.class, app);
    }

    @Test
    void 짧은_기획서는_통째로_보내고_다음_질문에도_남는다() throws Exception {
        long id = attach("휴가 기획서.md", "# 휴가 신청\n반차는 0.5일", 200).path("id").asLong();
        assertEquals("휴가 기획서.md", state().path("documents").path(0).path("fileName").asText());
        assertFalse(state().path("documents").path(0).has("content"));

        LLM.responses.add(body -> text("네"));
        LLM.responses.add(body -> text("네"));
        send("기획서를 봐줘");
        await();
        assertTrue(question(0).contains("반차는 0.5일") && question(0).contains("휴가 기획서.md"), question(0));
        send("더 봐줘");
        await();
        assertTrue(question(1).contains("반차는 0.5일"));

        // 다른 사용자의 대화에서는 뺄 수 없다
        Cookie me = admin;
        admin = member(AppUser.AUTHORITY_APPLICATION_ADMIN);
        call(delete(api("/chat/documents/" + id)).param("objectCode", VIEW), null, 200);
        assertEquals(0, state().path("documents").size());
        admin = me;
        assertEquals(1, documentCount());

        call(delete(api("/chat/documents/" + id)).param("objectCode", VIEW), null, 200);
        LLM.responses.add(body -> text("네"));
        send("문서 없이");
        await();
        assertFalse(question(2).contains("<documents>"));
    }

    @Test
    void 긴_기획서는_목차를_주고_찾아_읽게_한다() throws Exception {
        StringBuilder text = new StringBuilder();
        for(int i = 1; i <= 60; i++) {
            text.append("# ").append(i).append("장\n").append("설명 문장입니다. ".repeat(60)).append("\n");
        }
        text.append("# 승인 화면\n팀장은 휴가를 승인하거나 반려한다\n");
        long id = attach("긴 기획서.txt", text.toString(), 200).path("id").asLong();

        LLM.responses.add(body -> tool("search_document", Map.of("query", "휴가 반려")));
        LLM.responses.add(body -> tool("read_document", Map.of("document", id, "line", 121)));
        LLM.responses.add(body -> tool("read_document", Map.of("document", id)));
        LLM.responses.add(body -> tool("read_document", Map.of("document", 999999)));
        LLM.responses.add(body -> text("읽었습니다"));
        send("승인 화면을 설명해줘");
        JsonNode state = await();

        assertTrue(question(0).contains("121: # 승인 화면") && !question(0).contains("팀장은 휴가를"), "목차만 있다");
        assertTrue(question(0).length() < 20_000);
        assertTrue(toolOutput(1).contains("문서 " + id + ", 122줄 (# 승인 화면)"), toolOutput(1));
        assertTrue(toolOutput(2).contains("팀장은 휴가를 승인하거나 반려한다") && toolOutput(2).contains("문서 끝"), toolOutput(2));
        assertTrue(toolOutput(3).contains("이어서 읽으려면 line: "), "나눠서 준다");
        assertTrue(toolOutput(4).contains("긴 기획서.txt"), "있는 문서를 알려준다");
        assertEquals("첨부 문서에서 찾기", last(state).path("steps").path(0).path("label").asText());
    }

    @Test
    void 첨부_문서는_대화와_함께_지워진다() throws Exception {
        for(int i = 0; i < 5; i++) {
            attach(i + ".txt", "내용", 200);
        }
        assertTrue(attach("6.txt", "내용", 400).path("message").asText().contains("5개"));
        attach("a.hwp", "내용", 400);
        assertEquals(5, documentCount());
        call(delete(api("/chat")).param("objectCode", VIEW), null, 200);
        assertEquals(0, documentCount());

        // 임시 대화
        call(put(api("/chat/retention")), Map.of("objectCode", VIEW, "temporary", true), 200);
        attach("a.txt", "내용", 200);
        assertTrue(state().path("temporary").asBoolean());
        cleaner.cleanup(LocalDateTime.now().plusMinutes(59));
        assertEquals(1, documentCount());
        cleaner.cleanup(LocalDateTime.now().plusMinutes(61));
        assertEquals(0, documentCount());

        // 보관하는 대화
        call(put(api("/chat/retention")), Map.of("objectCode", VIEW, "temporary", false), 200);
        attach("a.txt", "내용", 200);
        cleaner.cleanup(LocalDateTime.now().plusDays(29));
        assertEquals(1, documentCount());
        cleaner.cleanup(LocalDateTime.now().plusDays(30));
        assertEquals(0, documentCount());
    }

    // ================= 보관 방식 =================

    private void retention(boolean temporary, int status) throws Exception {
        call(put(api("/chat/retention")), Map.of("objectCode", VIEW, "temporary", temporary), status);
    }

    private void usedBefore(Duration time) {
        LocalDateTime usedAt = LocalDateTime.now().minus(time);
        jdbcTemplate.update("update ai_conversation set last_used_at = ?, used_date = ? where application_id = ?", usedAt, usedAt.toLocalDate(), app);
        jdbcTemplate.update("update ai_chat_message set created_date = ? where application_id = ?", usedAt.toLocalDate(), app);
    }

    private long rows(String table) {
        return jdbcTemplate.queryForObject("select count(*) from " + table + " where application_id = ?", Long.class, app);
    }

    private void ask() throws Exception {
        LLM.responses.add(body -> text("네"));
        send("안녕");
        await();
    }

    @Test
    void 임시_대화는_마지막_사용_뒤_한_시간이_지나면_지운다() throws Exception {
        assertFalse(state().path("temporary").asBoolean());
        ask();
        assertTrue(state().path("expiresInMs").isNull());
        usedBefore(Duration.ofHours(5));
        // 바꾼 때부터 센다
        retention(true, 200);
        long left = state().path("expiresInMs").asLong();
        assertTrue(left > 3_500_000 && left <= 3_600_000, "" + left);

        usedBefore(Duration.ofMinutes(59));
        cleaner.cleanup(LocalDateTime.now());
        assertEquals(2, state().path("messages").size());
        // 다시 쓰면 늘어난다
        ask();
        assertTrue(state().path("expiresInMs").asLong() > 3_500_000);

        usedBefore(Duration.ofMinutes(61));
        cleaner.cleanup(LocalDateTime.now());
        assertEquals(0, rows("ai_conversation"));
        assertEquals(0, rows("ai_chat_message"));

        // 고른 방식을 기억하고, 정리 주기 전에 열어도 지난 대화는 보이지 않는다
        ask();
        usedBefore(Duration.ofMinutes(61));
        JsonNode state = state();
        assertTrue(state.path("temporary").asBoolean());
        assertEquals(0, state.path("messages").size());
        assertEquals(0, rows("ai_chat_message"));

        retention(false, 200);
        assertFalse(state().path("temporary").asBoolean());
    }

    @Test
    void 답하는_중인_임시_대화는_지우지_않는다() throws Exception {
        retention(true, 200);
        ask();
        usedBefore(Duration.ofHours(2));
        jdbcTemplate.update("update ai_chat_message set status = 'RUNNING', heartbeat_at = ? where application_id = ? and role = 'ASSISTANT'", LocalDateTime.now(), app);
        cleaner.cleanup(LocalDateTime.now());
        assertEquals(1, rows("ai_conversation"));

        jdbcTemplate.update("update ai_chat_message set heartbeat_at = ? where application_id = ?", LocalDateTime.now().minusMinutes(5), app);
        cleaner.cleanup(LocalDateTime.now());
        assertEquals(0, rows("ai_conversation"));
    }

    @Test
    void 보관하는_대화는_30일을_둔다() throws Exception {
        ask();
        usedBefore(Duration.ofDays(29));
        cleaner.cleanup(LocalDateTime.now());
        assertEquals(1, rows("ai_conversation"));
        assertEquals(2, rows("ai_chat_message"));

        usedBefore(Duration.ofDays(30));
        cleaner.cleanup(LocalDateTime.now());
        assertEquals(0, rows("ai_conversation"));
        assertEquals(0, rows("ai_chat_message"));
    }

    @Test
    void 임시_대화만_허용하면_있던_대화도_임시가_되고_보관을_고를_수_없다() throws Exception {
        ask();
        usedBefore(Duration.ofDays(3));
        call(put(api("/setting")), Map.of("provider", "OPENAI", "model", "gpt-x", "apiKey", "", "temporaryOnly", true), 200);

        // 켜자마자 지워지지는 않는다
        cleaner.cleanup(LocalDateTime.now());
        JsonNode state = state();
        assertEquals(2, state.path("messages").size());
        assertTrue(state.path("temporary").asBoolean());
        retention(false, 403);

        // temporaryOnly 를 모르는 요청은 설정을 바꾸지 않는다
        call(put(api("/setting")), Map.of("provider", "OPENAI", "model", "gpt-x", "apiKey", ""), 200);
        assertTrue(call(get(api("/setting")), null, 200).path("temporaryOnly").asBoolean());
        call(delete(api("/chat")).param("objectCode", VIEW), null, 200);
        assertTrue(state().path("temporary").asBoolean());
    }
}
