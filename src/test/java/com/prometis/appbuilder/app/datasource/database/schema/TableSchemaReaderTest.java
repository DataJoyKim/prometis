package com.prometis.appbuilder.app.datasource.database.schema;

import com.prometis.appbuilder.app.datasource.database.DatabaseKind;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 테이블/컬럼 읽기의 경계: 연결의 현재 스키마만 보고, 테이블 이름의 LIKE 패턴 문자(_)는 글자 그대로 찾는다.
 * H2 는 MSSQL 과 같은 규칙(현재 catalog + 현재 schema)으로 읽는다.
 */
class TableSchemaReaderTest {
    private static DriverManagerDataSource dataSource;

    @BeforeAll
    static void setUp() throws Exception {
        dataSource = new DriverManagerDataSource();
        dataSource.setUrl("jdbc:h2:mem:schema-reader;DB_CLOSE_DELAY=-1");
        try(Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE EMP_LIST (EMP_ID VARCHAR(10) PRIMARY KEY, EMP_NAME VARCHAR(50))");
            st.execute("CREATE TABLE EMPXLIST (SECRET_COL VARCHAR(10))");
            st.execute("CREATE SCHEMA OTHER_SCHEMA");
            st.execute("CREATE TABLE OTHER_SCHEMA.SALARY (AMOUNT INT)");
        }
    }

    @Test
    void 테이블_목록은_현재_스키마만() throws Exception {
        List<String> tables = TableSchemaReader.readTables(DatabaseKind.MSSQL, dataSource, null, 100);
        assertTrue(tables.containsAll(List.of("EMP_LIST", "EMPXLIST")), tables.toString());
        assertFalse(tables.contains("SALARY"), tables.toString());
    }

    @Test
    void 목록_필터는_와일드카드가_아니다() throws Exception {
        assertEquals(List.of("EMP_LIST"), TableSchemaReader.readTables(DatabaseKind.MSSQL, dataSource, "p_l", 100));
        assertTrue(TableSchemaReader.readTables(DatabaseKind.MSSQL, dataSource, "%", 100).isEmpty());
    }

    @Test
    void 목록은_한도보다_하나_더_돌려준다() throws Exception {
        assertEquals(2, TableSchemaReader.readTables(DatabaseKind.MSSQL, dataSource, "EMP", 1).size());
    }

    @Test
    void 컬럼은_이름이_정확히_같은_테이블만() throws Exception {
        List<ColumnSchema> columns = TableSchemaReader.readColumns(DatabaseKind.MSSQL, dataSource, "EMP_LIST");
        assertEquals(List.of("EMP_ID", "EMP_NAME"), columns.stream().map(ColumnSchema::getColumnName).toList());
        assertTrue(columns.get(0).getPrimaryKey());

        assertTrue(TableSchemaReader.readColumns(DatabaseKind.MSSQL, dataSource, "SALARY").isEmpty());
    }
}
