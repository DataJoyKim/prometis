package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.view.ViewActionRepository;
import com.prometis.appbuilder.app.view.domain.ViewAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 화면 액션의 초기 실행 순서 저장 API. 콘솔 인증 필터는 addFilters=false 로 건너뛴다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:view-action;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc(addFilters = false)
class ViewActionRestControllerTest {
    private static final String APP = "app1";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ViewActionRepository repository;

    private Long init;
    private Long search;
    private Long other;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        init = save(APP, "V001", "init", null);
        search = save(APP, "V001", "search", 5);
        other = save(APP, "V002", "init", 1);
    }

    @Test
    void 보낸_순서로_바꾸고_빠진_액션은_비운다() throws Exception {
        saveOrder("[{\"id\":" + init + ",\"initOrder\":1}]").andExpect(status().isOk());

        assertEquals(1, orderOf(init));
        assertNull(orderOf(search));
        assertEquals(1, orderOf(other));
    }

    @Test
    void 다른_화면의_액션이나_잘못된_순서는_거부하고_아무것도_바꾸지_않는다() throws Exception {
        saveOrder("[{\"id\":" + init + ",\"initOrder\":1},{\"id\":" + other + ",\"initOrder\":2}]").andExpect(status().isBadRequest());
        saveOrder("[{\"id\":" + init + ",\"initOrder\":0}]").andExpect(status().isBadRequest());
        saveOrder("[{\"id\":" + init + ",\"initOrder\":1},{\"id\":" + init + ",\"initOrder\":2}]").andExpect(status().isBadRequest());

        assertNull(orderOf(init));
        assertEquals(5, orderOf(search));
    }

    @Test
    void 액션을_고쳐_저장해도_순서는_그대로다() throws Exception {
        mockMvc.perform(post("/" + APP + "/console/api/action/upsert").contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"" + search + "\",\"objectCode\":\"V001\",\"actionName\":\"search2\",\"type\":\"SCRIPT\"}"))
                .andExpect(status().isOk());

        assertEquals("search2", repository.findById(search).orElseThrow().getActionName());
        assertEquals(5, orderOf(search));
    }

    private ResultActions saveOrder(String actions) throws Exception {
        return mockMvc.perform(put("/" + APP + "/console/api/action/init-order").contentType(MediaType.APPLICATION_JSON)
                .content("{\"objectCode\":\"V001\",\"actions\":" + actions + "}"));
    }

    private Integer orderOf(Long id) {
        return repository.findById(id).orElseThrow().getInitOrder();
    }

    private Long save(String applicationId, String objectCode, String actionName, Integer initOrder) {
        return repository.save(ViewAction.builder().applicationId(applicationId).objectCode(objectCode)
                .actionName(actionName).type("SCRIPT").initOrder(initOrder).build()).getId();
    }
}
