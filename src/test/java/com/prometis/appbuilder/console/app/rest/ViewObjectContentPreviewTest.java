package com.prometis.appbuilder.console.app.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.app.view.ViewObjectContentRepository;
import com.prometis.appbuilder.app.view.ViewObjectRepository;
import com.prometis.appbuilder.app.view.code.ObjectType;
import com.prometis.appbuilder.app.view.domain.ViewObject;
import com.prometis.appbuilder.app.view.domain.ViewObjectContent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 화면빌더 Preview: 저장하지 않은 배치로 미리보기를 만들고, 저장된 내용은 그대로 둔다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:view-content-preview;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=update",
        "spring.quartz.auto-startup=false",
        "platform.mcp.public-base-url=https://other.example.com"
})
@AutoConfigureMockMvc(addFilters = false)
class ViewObjectContentPreviewTest {
    private static final String APP = "previewapp";
    private static final String SAVED = "[]";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired MockMvc mockMvc;
    @Autowired ViewObjectRepository viewObjectRepository;
    @Autowired ViewObjectContentRepository contentRepository;

    @BeforeEach
    void setUp() {
        if(viewObjectRepository.findByApplicationIdAndObjectCode(APP, "PV").isEmpty()) {
            viewObjectRepository.save(view("PV", ObjectType.VIEW_BUILDER));
            viewObjectRepository.save(view("NEW", ObjectType.VIEW_BUILDER));
            viewObjectRepository.save(view("SRC", ObjectType.FILE));
            contentRepository.save(ViewObjectContent.builder().applicationId(APP).objectCode("PV").content(SAVED).build());
        }
    }

    private static ViewObject view(String code, ObjectType type) {
        return ViewObject.builder().applicationId(APP).objectCode(code).objectName(code).type(type)
                .useAuthValidation(true).usePermissionValidation(false).useToolbar(false).build();
    }

    private MvcResult preview(String objectCode, String content) throws Exception {
        return mockMvc.perform(post("/" + APP + "/console/api/object-content/preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"objectCode\":\"" + objectCode + "\",\"content\":" + content + "}")).andReturn();
    }

    private static JsonNode json(MvcResult result) throws Exception {
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String previewedContent(JsonNode created) throws Exception {
        // public-base-url 이 콘솔 주소와 달라도 같은 서버에서 열리도록 경로만 준다
        String url = created.path("url").asText();
        assertTrue(url.startsWith("/mcp/preview/"), url);
        assertEquals(200, mockMvc.perform(get(url)).andReturn().getResponse().getStatus());
        return json(mockMvc.perform(get(url + "/definition")).andReturn()).path("viewObjectContent").path("content").asText();
    }

    @Test
    void 저장하지_않은_배치를_미리_보고_저장된_내용은_그대로다() throws Exception {
        String draft = "[{\"type\":\"custom-html\",\"id\":\"h1\",\"htmlContent\":\"<b>초안</b>\",\"children\":[]}]";
        MvcResult result = preview("PV", draft);
        assertEquals(200, result.getResponse().getStatus());
        assertTrue(previewedContent(json(result)).contains("<b>초안</b>"));
        assertEquals(SAVED, contentRepository.findByApplicationIdAndObjectCode(APP, "PV").orElseThrow().getContent());
    }

    @Test
    void 한_번도_저장하지_않은_화면도_미리_본다() throws Exception {
        assertEquals("[]", previewedContent(json(preview("NEW", "[]"))));
        assertTrue(contentRepository.findByApplicationIdAndObjectCode(APP, "NEW").isEmpty());
    }

    @Test
    void 문제가_있는_화면도_막지_않는다() throws Exception {
        JsonNode created = json(preview("PV", "[{\"type\":\"no-such\",\"id\":\"x\",\"children\":[]}]"));
        assertTrue(created.path("errors").isArray(), created.toString());
        assertTrue(previewedContent(created).contains("no-such"));
    }

    @Test
    void 미리볼_수_없는_요청은_400() throws Exception {
        assertEquals(400, preview("NOPE", "[]").getResponse().getStatus());
        assertEquals(400, preview("SRC", "[]").getResponse().getStatus());
        MvcResult notArray = preview("PV", "{}");
        assertEquals(400, notArray.getResponse().getStatus());
        assertFalse(json(notArray).path("message").asText().isBlank());
    }
}
