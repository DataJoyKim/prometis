package com.prometis.appbuilder.app.entity;

import com.prometis.appbuilder.app.datasource.LookupKey;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.entity.code.ColumnType;
import com.prometis.appbuilder.app.entity.code.EntityResultCode;
import com.prometis.appbuilder.app.entity.code.NullResolveType;
import com.prometis.appbuilder.app.entity.code.SelectWhereType;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.Statement;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Entity 노드의 실행을 H2 메모리 DB 로 끝까지 본다.
 * H2 는 MySQL Connector/J 처럼 executeQuery() 로 보낸 등록/수정/삭제를 거부하므로, DML 실행 방식도 함께 확인된다.
 */
class EntityServiceTest {
    private static final String APP = "entity-test";
    private static final String DS = "H2";

    private HikariDataSource dataSource;
    private EntityRepository entityRepository;
    private EntityService entityService;

    @BeforeEach
    void setUp() throws Exception {
        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl("jdbc:h2:mem:entity" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("create table goal (goalId bigint auto_increment primary key, goalName varchar(100), goalKind varchar(20), memo varchar(100))");
            stmt.execute("insert into goal (goalName, goalKind, memo) values ('기존', 'EVAL', '메모')");
        }
        DataSourceDatabaseRegister.getDataSourceMap().put(LookupKey.generateKey(APP, DS), dataSource);

        entityRepository = mock(EntityRepository.class);
        entityService = new EntityService(entityRepository, new EntityConfig());
    }

    @AfterEach
    void tearDown() {
        DataSourceDatabaseRegister.unregister(APP, DS);
        dataSource.close();
    }

    private void entity(String name, List<EntityColumn> columns) {
        when(entityRepository.findByApplicationIdAndEntityName(APP, name)).thenReturn(Optional.of(Entity.builder()
                .applicationId(APP).entityName(name).displayName(name).dataSourceName(DS).tableName("goal").entityColumns(columns).build()));
    }

    /**
     * goalId: 자동증가 키 (등록 때 비면 뺀다)
     * goalName: 등록/수정 때 비면 예외
     * goalKind: 등록 때 비면 null, 수정 때 비면 그 컬럼은 수정하지 않는다
     * memo: 등록 때 비면 뺀다 (값이 있으면 넣어야 한다)
     */
    private List<EntityColumn> goalColumns() {
        return List.of(
                EntityColumn.builder().columnName("goalId").displayName("id").useKey(true).columnType(ColumnType.NUMBER)
                        .insertNullResolveType(NullResolveType.EXCLUDE_QUERY).selectWhereType(SelectWhereType.COMPARE_NOT_REQUIRED).selectWhereCompareOperator("=").build(),
                EntityColumn.builder().columnName("goalName").displayName("이름").useKey(false).columnType(ColumnType.STRING)
                        .insertNullResolveType(NullResolveType.EXCEPTION).updateNullResolveType(NullResolveType.EXCEPTION).build(),
                EntityColumn.builder().columnName("goalKind").displayName("종류").useKey(false).columnType(ColumnType.STRING)
                        .insertNullResolveType(NullResolveType.SET_NULL).updateNullResolveType(NullResolveType.EXCLUDE_QUERY).build(),
                EntityColumn.builder().columnName("memo").displayName("메모").useKey(false).columnType(ColumnType.STRING)
                        .insertNullResolveType(NullResolveType.EXCLUDE_QUERY).updateNullResolveType(NullResolveType.EXCLUDE_QUERY).build()
        );
    }

    private static Map<String, Object> row(Object... keyValues) {
        Map<String, Object> row = new HashMap<>();
        for(int i = 0; i < keyValues.length; i += 2) {
            row.put((String) keyValues[i], keyValues[i + 1]);
        }
        return row;
    }

    private EntityResult run(String name, Map<String, Object>... rows) {
        return entityService.execute(APP, name, EntityRequest.builder().contents(List.of(rows)).build());
    }

    private List<Map<String, Object>> selectAll() throws Exception {
        entity("GOAL_ALL", goalColumns());
        return run("GOAL_ALL", row("_status", "R", "_seq", "1")).getResults();
    }

    @Test
    void 등록은_행의_값으로_null_처리를_정한다() throws Exception {
        entity("GOAL", goalColumns());

        // 예외처리 컬럼(goalName)에 값이 있으면 등록된다 (예전에는 값이 있어도 늘 예외였다)
        // 제외 컬럼(memo)에 값이 있으면 넣는다 (예전에는 값이 있어도 늘 빠졌다). 자동증가 키(goalId)는 비어서 빠진다
        EntityResult result = run("GOAL", row("_status", "C", "_seq", "1", "goalName", "새 목표", "goalKind", "KPI", "memo", "꼭 넣기"));

        assertEquals(EntityResultCode.SUCCESS, result.getResultCode(), String.valueOf(result.getResults()));
        Map<String, Object> inserted = selectAll().stream().filter(r -> "새 목표".equals(r.get("GOALNAME"))).findFirst().orElseThrow();
        assertEquals("KPI", inserted.get("GOALKIND"));
        assertEquals("꼭 넣기", inserted.get("MEMO"));
    }

    @Test
    void 예외처리_컬럼이_비면_그_행만_실패하고_나머지는_실행한다() throws Exception {
        entity("GOAL", goalColumns());

        EntityResult result = run("GOAL",
                row("_status", "C", "_seq", "1", "goalKind", "KPI"),
                row("_status", "C", "_seq", "2", "goalName", "두번째"));

        assertEquals(EntityResultCode.FAILURE, result.getResultCode());
        Map<String, Object> error = result.getResults().get(0);
        assertEquals("1", error.get("_seq"));
        assertEquals(EntityService.QUERY_GENERATION_ERROR_CODE, error.get("errorCode"));
        assertTrue(String.valueOf(error.get("message")).contains("goalName"), String.valueOf(error.get("message")));
        assertTrue(selectAll().stream().anyMatch(r -> "두번째".equals(r.get("GOALNAME"))), "실패한 행 뒤의 행은 실행된다");
    }

    @Test
    void 수정은_키로_행을_고르고_수정용_null_처리를_쓴다() throws Exception {
        entity("GOAL", goalColumns());

        // goalKind 는 비어 있어 (수정용: 제외) 그대로 두고, goalName 만 바꾼다
        EntityResult result = run("GOAL", row("_status", "U", "_seq", "1", "goalId", 1L, "goalName", "바뀐 이름"));

        assertEquals(EntityResultCode.SUCCESS, result.getResultCode(), String.valueOf(result.getResults()));
        Map<String, Object> updated = selectAll().get(0);
        assertEquals("바뀐 이름", updated.get("GOALNAME"));
        assertEquals("EVAL", updated.get("GOALKIND"), "비어 있는 제외 컬럼은 수정하지 않는다");
        assertEquals("메모", updated.get("MEMO"));
    }

    @Test
    void 키_값이_없거나_키_컬럼이_없으면_수정과_삭제를_하지_않는다() throws Exception {
        entity("GOAL", goalColumns());
        EntityResult noKeyValue = run("GOAL", row("_status", "U", "_seq", "1", "goalName", "전부 바뀌면 안 된다"));
        assertEquals(EntityResultCode.FAILURE, noKeyValue.getResultCode());
        assertTrue(String.valueOf(noKeyValue.getResults().get(0).get("message")).contains("키 컬럼 goalId"));

        List<EntityColumn> withoutKey = goalColumns().stream().map(c -> EntityColumn.builder().columnName(c.getColumnName())
                .displayName(c.getDisplayName()).useKey(false).columnType(c.getColumnType()).build()).toList();
        entity("NO_KEY", withoutKey);
        EntityResult deleteAll = run("NO_KEY", row("_status", "D", "_seq", "1", "goalId", 1L));
        assertEquals(EntityResultCode.FAILURE, deleteAll.getResultCode());
        assertTrue(String.valueOf(deleteAll.getResults().get(0).get("message")).contains("키 컬럼이 없어"));

        assertEquals(1, selectAll().size(), "아무 행도 지워지지 않았다");
        assertEquals("기존", selectAll().get(0).get("GOALNAME"));
    }

    @Test
    void 조회와_삭제를_실행한다() throws Exception {
        entity("GOAL", goalColumns());

        // 조회는 등록/수정용 null 처리와 상관없이 모든 컬럼을 읽는다 (예전에는 비어 있는 예외처리 컬럼 때문에 조회도 실패했다)
        EntityResult read = run("GOAL", row("_status", "R", "_seq", "7"));
        assertEquals(EntityResultCode.SUCCESS, read.getResultCode(), String.valueOf(read.getResults()));
        assertEquals(1, read.getResults().size());
        assertEquals("7", read.getResults().get(0).get("_seq"));
        assertTrue(read.getResults().get(0).containsKey("MEMO"), "모든 컬럼을 읽는다");

        EntityResult delete = run("GOAL", row("_status", "D", "_seq", "1", "goalId", 1L));
        assertEquals(EntityResultCode.SUCCESS, delete.getResultCode(), String.valueOf(delete.getResults()));
        assertTrue(selectAll().isEmpty());
    }

    @Test
    void status_가_없거나_틀리면_그_행만_실패한다() {
        entity("GOAL", goalColumns());

        EntityResult result = run("GOAL", row("_seq", "1", "goalName", "a"), row("_status", "X", "_seq", "2"), row("_status", "R", "_seq", "3"));

        assertEquals(EntityResultCode.FAILURE, result.getResultCode());
        assertTrue(String.valueOf(result.getResults().get(0).get("message")).contains("_status"));
        assertTrue(String.valueOf(result.getResults().get(1).get("message")).contains("[X]"));
        assertEquals("3", result.getResults().get(2).get("_seq"), "올바른 행은 실행된다");
    }
}
