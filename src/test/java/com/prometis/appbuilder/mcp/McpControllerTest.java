package com.prometis.appbuilder.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.platform.application.Application;
import com.prometis.appbuilder.platform.application.ApplicationRepository;
import com.prometis.appbuilder.app.security.appuser.AppUser;
import com.prometis.appbuilder.app.security.appuser.AppUserRepository;
import com.prometis.appbuilder.mcp.token.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * /mcp: 토큰 인증, 베타 허용, 범위(scope)별 도구 목록, Origin 차단, 호출/크기 한도.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:mcp-controller;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=update",
        "spring.quartz.auto-startup=false",
        "platform.mcp.calls-per-minute=8",
        "platform.mcp.max-request-bytes=4000"
})
@AutoConfigureMockMvc(addFilters = false)
class McpControllerTest {
    private static final String APP = "mcpapp";
    private static final Long ADMIN = 9001L;
    private static final Long MEMBER = 9002L;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired MockMvc mockMvc;
    @Autowired ApplicationRepository applicationRepository;
    @Autowired AppUserRepository appUserRepository;
    @Autowired McpTokenService tokenService;
    @Autowired McpSettingService settingService;
    @Autowired McpTokenRepository tokenRepository;

    @BeforeEach
    void setUp() {
        if(applicationRepository.findByApplicationId(APP).isEmpty()) {
            applicationRepository.save(Application.builder().applicationId(APP).name(APP).status("ACTIVE").build());
            appUserRepository.save(AppUser.builder().applicationId(APP).userId(ADMIN).authority(AppUser.AUTHORITY_APPLICATION_ADMIN).build());
            appUserRepository.save(AppUser.builder().applicationId(APP).userId(MEMBER).authority(AppUser.AUTHORITY_APPLICATION_USER).build());
        }
        tokenRepository.deleteAll();
        settingService.changeEnabled(APP, true);
    }

    private String issue(List<String> scopes) {
        return tokenService.issue(APP, ADMIN, "test", scopes, null).token();
    }

    private MockHttpServletRequestBuilder rpc(String token, String body) {
        MockHttpServletRequestBuilder request = post("/mcp").contentType(MediaType.APPLICATION_JSON).content(body);
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }

    private static String call(int id, String method, String params) {
        return "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method + "\"" + (params == null ? "" : ",\"params\":" + params) + "}";
    }

    private static JsonNode json(MvcResult result) throws Exception {
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void 토큰이_없거나_틀리면_401() throws Exception {
        MvcResult none = mockMvc.perform(rpc(null, call(1, "ping", null))).andReturn();
        assertEquals(401, none.getResponse().getStatus());
        assertEquals("Bearer", none.getResponse().getHeader("WWW-Authenticate"));

        assertEquals(401, mockMvc.perform(rpc("pmcp_wrong", call(1, "ping", null))).andReturn().getResponse().getStatus());
    }

    @Test
    void 브라우저_Origin_요청은_403() throws Exception {
        String token = issue(List.of("read"));
        assertEquals(403, mockMvc.perform(rpc(token, call(1, "ping", null)).header("Origin", "https://evil.example")).andReturn().getResponse().getStatus());
    }

    @Test
    void GET은_405() throws Exception {
        assertEquals(405, mockMvc.perform(get("/mcp")).andReturn().getResponse().getStatus());
    }

    @Test
    void 초기화와_핑() throws Exception {
        String token = issue(List.of("read"));
        JsonNode init = json(mockMvc.perform(rpc(token, call(1, "initialize",
                "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}"))).andReturn());
        assertEquals("2025-06-18", init.path("result").path("protocolVersion").asText());
        assertTrue(init.path("result").path("capabilities").has("tools"));
        assertFalse(init.path("result").path("instructions").asText().isBlank());

        assertEquals(202, mockMvc.perform(rpc(token, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}")).andReturn().getResponse().getStatus());
        assertTrue(json(mockMvc.perform(rpc(token, call(2, "ping", null))).andReturn()).path("result").isObject());
        assertEquals(-32601, json(mockMvc.perform(rpc(token, call(3, "no/such", null))).andReturn()).path("error").path("code").asInt());
    }

    @Test
    void 도구_목록은_토큰_범위만큼만_보인다() throws Exception {
        Set<String> readOnly = toolNames(issue(List.of("read")));
        assertTrue(readOnly.contains("get_guide"));
        assertTrue(readOnly.contains("get_metadata"));
        assertFalse(readOnly.contains("validate_dsl"));

        Set<String> all = toolNames(issue(List.of("read", "validate")));
        assertTrue(all.containsAll(Set.of("validate_dsl", "preview_changes", "get_table_schema", "list_permissions")));

        // 범위 밖 도구를 직접 부르면 거부
        String readToken = issue(List.of("read"));
        JsonNode denied = json(mockMvc.perform(rpc(readToken, call(5, "tools/call", "{\"name\":\"validate_dsl\",\"arguments\":{}}"))).andReturn());
        assertTrue(denied.has("error") || denied.path("result").path("isError").asBoolean(), denied.toString());
    }

    private Set<String> toolNames(String token) throws Exception {
        JsonNode list = json(mockMvc.perform(rpc(token, call(1, "tools/list", null))).andReturn());
        Set<String> names = new TreeSet<>();
        list.path("result").path("tools").forEach(tool -> {
            names.add(tool.path("name").asText());
            assertTrue(tool.path("annotations").path("readOnlyHint").asBoolean(), tool.toString());
        });
        return names;
    }

    @Test
    void 도구_호출_결과() throws Exception {
        String token = issue(List.of("read"));
        JsonNode guide = json(mockMvc.perform(rpc(token, call(1, "tools/call", "{\"name\":\"get_guide\",\"arguments\":{}}"))).andReturn());
        assertFalse(guide.path("result").path("isError").asBoolean());
        assertTrue(guide.path("result").path("content").get(0).path("text").asText().contains("작업 순서"));

        JsonNode bad = json(mockMvc.perform(rpc(token, call(2, "tools/call", "{\"name\":\"get_guide\",\"arguments\":{\"topic\":\"nope\"}}"))).andReturn());
        assertTrue(bad.path("result").path("isError").asBoolean());

        JsonNode unknown = json(mockMvc.perform(rpc(token, call(3, "tools/call", "{\"name\":\"run_workflow\",\"arguments\":{}}"))).andReturn());
        assertEquals(-32602, unknown.path("error").path("code").asInt());
    }

    @Test
    void 베타가_꺼지면_403() throws Exception {
        String token = issue(List.of("read"));
        settingService.changeEnabled(APP, false);
        assertEquals(403, mockMvc.perform(rpc(token, call(1, "ping", null))).andReturn().getResponse().getStatus());
        assertThrows(McpException.class, () -> issue(List.of("read")));
    }

    @Test
    void 발급자가_관리자가_아니면_토큰이_멈춘다() throws Exception {
        assertThrows(McpException.class, () -> tokenService.issue(APP, MEMBER, "x", List.of("read"), null));

        String token = issue(List.of("read"));
        AppUser admin = appUserRepository.findByUserIdAndApplicationIdAndAuthority(ADMIN, APP, AppUser.AUTHORITY_APPLICATION_ADMIN).orElseThrow();
        appUserRepository.delete(admin);
        try {
            assertEquals(401, mockMvc.perform(rpc(token, call(1, "ping", null))).andReturn().getResponse().getStatus());
        }
        finally {
            appUserRepository.save(AppUser.builder().applicationId(APP).userId(ADMIN).authority(AppUser.AUTHORITY_APPLICATION_ADMIN).build());
        }
    }

    @Test
    void 유효기간_규칙() {
        McpToken token = tokenService.issue(APP, ADMIN, "x", List.of("read"), null).saved();
        assertEquals(90, java.time.Duration.between(token.getCreatedAt(), token.getExpiresAt()).toDays());
        assertThrows(McpException.class, () -> tokenService.issue(APP, ADMIN, "x", List.of("read"), 366));
        assertThrows(McpException.class, () -> tokenService.issue(APP, ADMIN, "x", List.of("read"), 0));
        assertThrows(McpException.class, () -> tokenService.issue(APP, ADMIN, "x", List.of(), 30));
        assertThrows(McpException.class, () -> tokenService.issue(APP, ADMIN, "x", List.of("execute"), 30));
    }

    @Test
    void 토큰은_해시로만_저장된다() {
        McpTokenService.IssuedToken issued = tokenService.issue(APP, ADMIN, "x", List.of("read"), null);
        McpToken saved = tokenRepository.findById(issued.saved().getId()).orElseThrow();
        assertNotEquals(issued.token(), saved.getTokenHash());
        assertFalse(saved.getTokenHash().contains(issued.token()));
        assertTrue(issued.token().startsWith(saved.getTokenPrefix()));
    }

    // 템플릿 오류는 응답이 시작된 뒤에 나므로 끝까지 그려지는지 본다
    @Test
    void 콘솔_화면이_그려진다() throws Exception {
        MvcResult app = mockMvc.perform(get("/" + APP + "/console/mcp")).andReturn();
        assertEquals(200, app.getResponse().getStatus());
        String appHtml = app.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(appHtml.contains("id=\"mcpTokenRows\""), appHtml);
        assertTrue(appHtml.trim().endsWith("</html>"));

        MvcResult platform = mockMvc.perform(get("/console/application")).andReturn();
        assertEquals(200, platform.getResponse().getStatus());
        String platformHtml = platform.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(platformHtml.contains("id=\"mcpEnabled\""));
        assertTrue(platformHtml.trim().endsWith("</html>"));
    }

    @Test
    void 플랫폼_콘솔_베타_허용() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/console/api/mcp/application/" + APP)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andReturn();
        assertFalse(settingService.get(APP).isEnabled());

        JsonNode list = json(mockMvc.perform(get("/console/api/mcp/application")).andReturn());
        boolean found = false;
        for(JsonNode row : list) {
            if(APP.equals(row.path("applicationId").asText())) {
                found = true;
                assertFalse(row.path("enabled").asBoolean());
            }
        }
        assertTrue(found);

        assertEquals(404, mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/console/api/mcp/application/no-such-app")
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andReturn().getResponse().getStatus());
    }

    @Test
    void 호출_한도와_크기_한도() throws Exception {
        String token = issue(List.of("read"));
        String big = call(1, "ping", null).replace("}", ",\"pad\":\"" + "x".repeat(5000) + "\"}");
        assertEquals(413, mockMvc.perform(rpc(token, big)).andReturn().getResponse().getStatus());

        int status = 200;
        for(int i = 0; i < 10 && status != 429; i++) {
            status = mockMvc.perform(rpc(token, call(i, "ping", null))).andReturn().getResponse().getStatus();
        }
        assertEquals(429, status);
    }
}
