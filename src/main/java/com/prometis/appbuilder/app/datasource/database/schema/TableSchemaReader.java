package com.prometis.appbuilder.app.datasource.database.schema;

import com.prometis.appbuilder.app.datasource.database.DatabaseKind;
import com.prometis.appbuilder.app.entity.code.ColumnType;

import javax.sql.DataSource;
import java.sql.*;
import java.util.*;

public class TableSchemaReader {

    public static List<ColumnSchema> readColumns(DatabaseKind databaseKind, DataSource dataSource, String tableName) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            String catalog = resolveCatalog(databaseKind, conn);
            String schema = resolveSchema(databaseKind, conn);
            String metaTableName = resolveTableName(databaseKind, tableName);

            Set<String> primaryKeyColumns = readPrimaryKeys(conn, catalog, schema, metaTableName);
            Map<String, String> comments = readCommentsQuietly(databaseKind, conn, schema, tableName);

            List<ColumnSchema> columns = new ArrayList<>();

            DatabaseMetaData metaData = conn.getMetaData();
            // getColumns 의 테이블 이름은 LIKE 패턴이라 _ 와 % 를 이스케이프해야 정확히 그 테이블만 읽는다 (EMP_LIST 가 EMPXLIST 까지 읽지 않게)
            try (ResultSet rs = metaData.getColumns(catalog, schema, escapePattern(metaData, metaTableName), null)) {
                while (rs.next()) {
                    String columnName = rs.getString("COLUMN_NAME");
                    int jdbcType = rs.getInt("DATA_TYPE");
                    String typeName = rs.getString("TYPE_NAME");

                    ColumnSchema column = new ColumnSchema();
                    column.setColumnName(columnName);
                    column.setDataType(typeName);
                    column.setColumnType(mapColumnType(jdbcType));
                    column.setPrimaryKey(primaryKeyColumns.contains(columnName.toUpperCase()));
                    column.setComment(comments.get(columnName.toUpperCase()));

                    columns.add(column);
                }
            }

            return columns;
        }
    }

    /**
     * 데이터소스 연결의 현재 catalog/schema(readColumns 와 같은 규칙) 안의 테이블·뷰 이름을 이름순으로 돌려준다.
     * MySQL/MariaDB = 접속 URL 의 DB, Oracle = 접속 계정 스키마, MSSQL = 기본 스키마. 같은 계정으로 보이는 다른 DB/스키마는 읽지 않는다.
     *
     * @param contains 이름에 들어 있어야 하는 글자 (대소문자 무시, 와일드카드 아님). null 이면 전부
     * @param limit    최대 개수. 더 있으면 limit + 1 개를 돌려주므로 호출한 쪽이 잘렸는지 알 수 있다
     */
    public static List<String> readTables(DatabaseKind databaseKind, DataSource dataSource, String contains, int limit) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            String catalog = resolveCatalog(databaseKind, conn);
            String schema = resolveSchema(databaseKind, conn);
            String needle = contains == null || contains.isBlank() ? null : contains.trim().toLowerCase(Locale.ROOT);

            TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            DatabaseMetaData metaData = conn.getMetaData();
            try (ResultSet rs = metaData.getTables(catalog, schema, "%", null)) {
                while (rs.next()) {
                    String type = rs.getString("TABLE_TYPE");
                    if(type == null || !(type.equalsIgnoreCase("TABLE") || type.equalsIgnoreCase("BASE TABLE") || type.equalsIgnoreCase("VIEW"))) {
                        continue;
                    }
                    String name = rs.getString("TABLE_NAME");
                    if(name != null && (needle == null || name.toLowerCase(Locale.ROOT).contains(needle))) {
                        names.add(name);
                    }
                }
            }

            List<String> result = new ArrayList<>();
            for(String name : names) {
                if(result.size() > limit) {
                    break;
                }
                result.add(name);
            }
            return result;
        }
    }

    static String escapePattern(DatabaseMetaData metaData, String name) throws SQLException {
        String escape = metaData.getSearchStringEscape();
        if(name == null || escape == null || escape.isEmpty()) {
            return name;
        }
        StringBuilder out = new StringBuilder();
        for(char c : name.toCharArray()) {
            if(c == '_' || c == '%' || escape.indexOf(c) == 0) {
                out.append(escape);
            }
            out.append(c);
        }
        return out.toString();
    }

    // 컬럼 설명은 있으면 좋은 정보라, 읽지 못해도(권한, DB 차이) 컬럼 목록은 돌려준다
    private static Map<String, String> readCommentsQuietly(DatabaseKind databaseKind, Connection conn, String schema, String tableName) {
        try {
            return readComments(databaseKind, conn, schema, tableName);
        }
        catch (SQLException e) {
            return new HashMap<>();
        }
    }

    private static String resolveCatalog(DatabaseKind databaseKind, Connection conn) throws SQLException {
        if (DatabaseKind.ORACLE.equals(databaseKind)) {
            return null;
        }

        return conn.getCatalog();
    }

    private static String resolveSchema(DatabaseKind databaseKind, Connection conn) throws SQLException {
        if (DatabaseKind.ORACLE.equals(databaseKind)) {
            String schema = conn.getSchema();
            return (schema != null) ? schema.toUpperCase() : conn.getMetaData().getUserName().toUpperCase();
        }

        if (DatabaseKind.MYSQL.equals(databaseKind) || DatabaseKind.MARIADB.equals(databaseKind)) {
            return null;
        }

        try {
            return conn.getSchema();
        }
        catch (SQLException e) {
            return null;
        }
    }

    private static String resolveTableName(DatabaseKind databaseKind, String tableName) {
        if (DatabaseKind.ORACLE.equals(databaseKind)) {
            return tableName.toUpperCase();
        }

        return tableName;
    }

    private static Set<String> readPrimaryKeys(Connection conn, String catalog, String schema, String tableName) throws SQLException {
        Set<String> primaryKeyColumns = new HashSet<>();

        DatabaseMetaData metaData = conn.getMetaData();
        try (ResultSet rs = metaData.getPrimaryKeys(catalog, schema, tableName)) {
            while (rs.next()) {
                primaryKeyColumns.add(rs.getString("COLUMN_NAME").toUpperCase());
            }
        }

        return primaryKeyColumns;
    }

    private static Map<String, String> readComments(DatabaseKind databaseKind, Connection conn, String schema, String tableName) throws SQLException {
        Map<String, String> comments = new HashMap<>();

        String sql;
        switch (databaseKind) {
            case MYSQL:
            case MARIADB:
                sql = "SELECT COLUMN_NAME, COLUMN_COMMENT FROM INFORMATION_SCHEMA.COLUMNS " +
                        "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?";
                try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                    stmt.setString(1, tableName);
                    try (ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            putIfPresent(comments, rs.getString("COLUMN_NAME"), rs.getString("COLUMN_COMMENT"));
                        }
                    }
                }
                break;

            case MSSQL:
                sql = "SELECT c.name AS COLUMN_NAME, CAST(ep.value AS NVARCHAR(4000)) AS COLUMN_COMMENT " +
                        "FROM sys.columns c " +
                        "LEFT JOIN sys.extended_properties ep " +
                        "  ON ep.major_id = c.object_id AND ep.minor_id = c.column_id AND ep.name = 'MS_Description' " +
                        "WHERE c.object_id = OBJECT_ID(?)";
                try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                    stmt.setString(1, (schema != null) ? schema + "." + tableName : tableName);
                    try (ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            putIfPresent(comments, rs.getString("COLUMN_NAME"), rs.getString("COLUMN_COMMENT"));
                        }
                    }
                }
                break;

            case ORACLE:
                sql = "SELECT COLUMN_NAME, COMMENTS FROM ALL_COL_COMMENTS WHERE TABLE_NAME = ? AND OWNER = ?";
                try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                    stmt.setString(1, tableName.toUpperCase());
                    stmt.setString(2, schema);
                    try (ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            putIfPresent(comments, rs.getString("COLUMN_NAME"), rs.getString("COMMENTS"));
                        }
                    }
                }
                break;

            default:
                break;
        }

        return comments;
    }

    private static void putIfPresent(Map<String, String> comments, String columnName, String comment) {
        if (comment != null && !comment.isEmpty()) {
            comments.put(columnName.toUpperCase(), comment);
        }
    }

    private static ColumnType mapColumnType(int jdbcType) {
        switch (jdbcType) {
            case Types.CHAR:
            case Types.VARCHAR:
            case Types.LONGVARCHAR:
            case Types.NCHAR:
            case Types.NVARCHAR:
            case Types.LONGNVARCHAR:
            case Types.CLOB:
            case Types.NCLOB:
                return ColumnType.STRING;

            case Types.TINYINT:
            case Types.SMALLINT:
            case Types.INTEGER:
            case Types.BIGINT:
            case Types.FLOAT:
            case Types.REAL:
            case Types.DOUBLE:
            case Types.DECIMAL:
            case Types.NUMERIC:
            case Types.BIT:
            case Types.BOOLEAN:
                return ColumnType.NUMBER;

            case Types.DATE:
                return ColumnType.DATE;

            case Types.TIME:
            case Types.TIME_WITH_TIMEZONE:
            case Types.TIMESTAMP:
            case Types.TIMESTAMP_WITH_TIMEZONE:
                return ColumnType.DATETIME;

            default:
                return ColumnType.STRING;
        }
    }
}
