package com.prometis.appbuilder.app.sql;

import com.prometis.appbuilder.app.executor.sql.SqlExecutor;
import com.prometis.appbuilder.app.executor.sql.SqlParameter;
import com.prometis.appbuilder.app.executor.sql.SqlQuery;
import com.prometis.appbuilder.app.executor.sql.parameterbind.ParameterBindType;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 등록/수정/삭제(DML)도 조회처럼 실행된다. H2 는 MySQL Connector/J 처럼 executeQuery() 로 보낸 DML 을 거부하므로
 * 예전 방식이면 여기서 SQLException 이 난다. (SqlExecutorTest 는 로컬 MariaDB 가 있어야 돌아간다)
 */
class SqlExecutorDmlTest {
    private HikariDataSource dataSource;
    private SqlExecutor sqlExecutor;

    @BeforeEach
    void setUp() throws Exception {
        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl("jdbc:h2:mem:sqlexec" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("create table item (id int primary key, name varchar(50))");
        }
        sqlExecutor = new SqlExecutor(dataSource);
    }

    @AfterEach
    void tearDown() {
        dataSource.close();
    }

    private static SqlQuery query(String sql, Object... nameValues) {
        List<SqlParameter> params = new java.util.ArrayList<>();
        for(int i = 0; i < nameValues.length; i += 2) {
            params.add(SqlParameter.builder().parameterName((String) nameValues[i]).parameterIndex(i / 2).value(nameValues[i + 1]).build());
        }
        return SqlQuery.builder().sql(sql).sqlParameters(params).build();
    }

    @Test
    void 등록_수정_삭제는_빈_목록을_조회는_행을_돌려준다() throws Exception {
        assertEquals(List.of(), sqlExecutor.execute("insert", query("insert into item (id, name) values (#{id}, #{name})", "id", 1, "name", "a"), ParameterBindType.NAME_BIND));
        assertEquals(List.of(), sqlExecutor.execute("update", query("update item set name = #{name} where id = #{id}", "name", "b", "id", 1), ParameterBindType.NAME_BIND));

        List<Map<String, Object>> rows = sqlExecutor.execute("select", query("select id, name from item where id = #{id}", "id", 1), ParameterBindType.NAME_BIND);
        assertEquals(1, rows.size());
        assertEquals("b", rows.get(0).get("NAME"));

        assertEquals(List.of(), sqlExecutor.execute("delete", query("delete from item where id = #{id}", "id", 1), ParameterBindType.NAME_BIND));
        assertTrue(sqlExecutor.execute("select", query("select id from item"), ParameterBindType.NAME_BIND).isEmpty());
    }
}
