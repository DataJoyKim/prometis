package com.prometis.appbuilder.platform.application;

import com.prometis.appbuilder.app.security.appuser.AppUser;
import com.prometis.appbuilder.app.view.ViewSourceStorage;
import com.prometis.appbuilder.platform.user.User;
import com.prometis.appbuilder.security.token.JwtProvider;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 애플리케이션 삭제. 모든 테이블에 애플리케이션 두 개의 행을 넣고 하나를 지워, 그쪽 행은 어느 테이블에도 남지 않고 다른 쪽은 그대로인지 본다.
 * 테이블 목록은 DB 에서 읽으므로 새 테이블이 삭제 대상에서 빠지면 이 테스트가 실패한다.
 * 모든 BIGINT 컬럼(외래키, 부모 ID)에 같은 번호를 넣어 행끼리 서로 이어지게 만든다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:purge;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.quartz.auto-startup=false",
        "platform.plugin.sync-interval=0"
})
@AutoConfigureMockMvc
class ApplicationPurgeServiceTest {
    private static final long TARGET = 1000;
    private static final long OTHER = 2000;
    // 애플리케이션에 속하지 않는 테이블
    private static final Set<String> SHARED_TABLES = Set.of("USERS", "REFRESH_TOKEN_STORE");
    private static final Set<String> SELF_REFERENCING = Set.of("MENU", "USER_GROUP");

    @TempDir
    static Path viewRoot;

    @DynamicPropertySource
    static void viewRoot(DynamicPropertyRegistry registry) {
        registry.add("platform.view.root-path", () -> viewRoot.toString());
    }

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JwtProvider jwtProvider;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ViewSourceStorage viewSourceStorage;

    private List<String> tables;

    @BeforeEach
    void setUp() {
        tables = jdbc.queryForList("select table_name from information_schema.tables where table_schema = 'PUBLIC' and table_type = 'BASE TABLE'", String.class);
        assertTrue(tables.containsAll(SHARED_TABLES), () -> "테이블: " + tables);

        jdbc.execute("set referential_integrity false");
        for(String table : tables) {
            jdbc.execute("delete from \"" + table + "\"");
            insert(table, TARGET, "target", TARGET);
            insert(table, OTHER, "other", OTHER);
            if(SELF_REFERENCING.contains(table)) {
                insert(table, TARGET + 1, "target", TARGET);
            }
        }
        jdbc.execute("set referential_integrity true");

        // 로그인 사용자 = users.id 1000 (target 의 관리자), 2000 (other 의 관리자)
        jdbc.update("update users set authority = ?", User.AUTHORITY_APPLICATION_ADMIN);
        jdbc.update("update app_user set authority = ?", AppUser.AUTHORITY_APPLICATION_ADMIN);

        viewSourceStorage.write("target", "PAGE1", "<p>1</p>");
        viewSourceStorage.write("other", "PAGE1", "<p>2</p>");
    }

    private void insert(String table, long id, String applicationId, long reference) {
        List<Map<String, Object>> columns = jdbc.queryForList("select column_name, data_type, is_nullable, character_maximum_length as max_length"
                + " from information_schema.columns where table_schema = 'PUBLIC' and table_name = ?", table);

        Map<String, String> values = new LinkedHashMap<>();
        for(Map<String, Object> column : columns) {
            String name = (String) column.get("COLUMN_NAME");
            String type = (String) column.get("DATA_TYPE");
            boolean required = "NO".equals(column.get("IS_NULLABLE"));

            if(name.equals("ID")) values.put(name, String.valueOf(id));
            else if(name.equals("APPLICATION_ID")) values.put(name, "'" + applicationId + "'");
            else if(type.equals("BIGINT")) values.put(name, String.valueOf(reference));
            else if(!required) continue;
            else if(type.startsWith("CHARACTER")) {
                String text = "x" + id;
                long max = ((Number) column.get("MAX_LENGTH")).longValue();
                values.put(name, "'" + (text.length() > max ? text.substring(0, (int) max) : text) + "'");
            }
            else if(type.startsWith("TIMESTAMP")) values.put(name, "current_timestamp");
            else if(type.equals("DATE")) values.put(name, "current_date");
            else if(type.equals("BOOLEAN")) values.put(name, "false");
            else if(type.startsWith("BINARY")) values.put(name, "X'00'");
            else values.put(name, "1");
        }
        jdbc.execute("insert into \"" + table + "\" (\"" + String.join("\",\"", values.keySet()) + "\") values (" + String.join(",", values.values()) + ")");
    }

    private Cookie tokenOf(long userId) {
        return new Cookie("accessToken", jwtProvider.generateAccessToken(userId));
    }

    private Map<String, Integer> countsOf(long id) {
        Map<String, Integer> counts = new TreeMap<>();
        for(String table : tables) {
            counts.put(table, jdbc.queryForObject("select count(*) from \"" + table + "\" where id in (?, ?)", Integer.class, id, id + 1));
        }
        return counts;
    }

    private void assertPurged() {
        countsOf(TARGET).forEach((table, count) ->
                assertEquals(SHARED_TABLES.contains(table) ? 1 : 0, count, table + " 의 삭제 대상 행 수"));
        countsOf(OTHER).forEach((table, count) -> assertEquals(1, count, table + " 의 다른 애플리케이션 행 수"));
        assertFalse(Files.exists(viewRoot.resolve("target")));
        assertTrue(viewSourceStorage.read("other", "PAGE1").isPresent());
    }

    @Test
    void 관리자가_지우면_딸린_데이터까지_모두_지워지고_다른_애플리케이션은_그대로다() throws Exception {
        mockMvc.perform(delete("/api/my-applications/target").param("confirm", "target").cookie(tokenOf(TARGET)))
                .andExpect(status().isOk());

        assertPurged();
    }

    @Test
    void 애플리케이션_콘솔에서도_지운다() throws Exception {
        mockMvc.perform(delete("/target/console/api/application-manage/target").param("confirm", "target").cookie(tokenOf(TARGET)))
                .andExpect(status().isOk());

        assertPurged();
    }

    @Test
    void 플랫폼_콘솔에서_지워도_딸린_데이터까지_지운다() throws Exception {
        jdbc.update("update users set authority = ? where id = ?", User.AUTHORITY_PLATFORM_ADMIN, OTHER);

        mockMvc.perform(delete("/console/api/application/" + TARGET).cookie(tokenOf(OTHER)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/console/api/application/" + TARGET).param("confirm", "target").cookie(tokenOf(OTHER)))
                .andExpect(status().isOk());

        assertPurged();
    }

    @Test
    void 관리자가_아니거나_확인용_ID가_다르면_아무것도_지우지_않는다() throws Exception {
        Map<String, Integer> before = countsOf(TARGET);

        // 로그인하지 않음
        mockMvc.perform(delete("/api/my-applications/target").param("confirm", "target"))
                .andExpect(status().isUnauthorized());
        // 다른 애플리케이션의 관리자
        mockMvc.perform(delete("/api/my-applications/target").param("confirm", "target").cookie(tokenOf(OTHER)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/other/console/api/application-manage/target").param("confirm", "target").cookie(tokenOf(OTHER)))
                .andExpect(status().isBadRequest());
        // 확인용 ID 가 없거나 다름
        mockMvc.perform(delete("/api/my-applications/target").cookie(tokenOf(TARGET)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/my-applications/target").param("confirm", "other").cookie(tokenOf(TARGET)))
                .andExpect(status().isBadRequest());
        // 일반 사용자로 가입한 애플리케이션
        jdbc.update("update app_user set authority = ? where id = ?", AppUser.AUTHORITY_APPLICATION_USER, TARGET);
        mockMvc.perform(delete("/api/my-applications/target").param("confirm", "target").cookie(tokenOf(TARGET)))
                .andExpect(status().isBadRequest());

        assertEquals(before, countsOf(TARGET));
        assertTrue(viewSourceStorage.read("target", "PAGE1").isPresent());
    }
}
