package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.app.datasource.LookupKey;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseMeta;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseMetaRepository;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.datasource.database.schema.ColumnSchema;
import com.prometis.appbuilder.app.datasource.database.schema.TableSchemaReader;
import com.prometis.appbuilder.mcp.McpProperties;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import com.prometis.appbuilder.mcp.token.McpSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 테이블 목록 / 테이블 컬럼. JDBC 메타데이터만 읽고 행은 읽지 않는다.
 *
 * 경계 두 겹:
 *  1) 애플리케이션: 데이터소스는 (토큰의 애플리케이션 + 이름)으로만 찾는다. 다른 애플리케이션의 데이터소스는 이름이 같아도 못 찾는다.
 *  2) DB 내부: 연결의 현재 catalog/schema 만 본다(TableSchemaReader). table 은 한정 이름(db.table, schema.table)을 받지 않고,
 *     LIKE 패턴 문자는 이스케이프해서 정확히 그 테이블만 읽는다. 테이블 목록 필터(contains)는 와일드카드가 아닌 부분 문자열이다.
 */
@Component
@RequiredArgsConstructor
public class GetTableSchemaTool implements McpTool {
    static final Pattern TABLE_NAME = Pattern.compile("[A-Za-z0-9_$#가-힣]{1,128}");
    static final int MAX_CONTAINS_LENGTH = 128;

    private final DataSourceDatabaseMetaRepository databaseRepository;
    private final McpSettingService settingService;
    private final McpProperties properties;

    @Override
    public String name() {
        return "get_table_schema";
    }

    @Override
    public String title() {
        return "테이블 스키마";
    }

    @Override
    public String description() {
        return "이 애플리케이션 데이터베이스 데이터소스의 테이블 목록(table 생략) 또는 테이블 하나의 컬럼(이름, DB 타입, 컬럼 유형, PK, 설명). "
                + "데이터소스 연결의 기본 DB/스키마 안만 본다. 행 데이터는 읽지 않는다. 쿼리·엔티티의 컬럼명은 반드시 여기서 확인한 실제 이름을 쓴다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "datasource", Schemas.string("데이터베이스 데이터소스 이름 (list_datasources)"),
                "table", Schemas.string("테이블 이름 (한정 이름 불가). 생략하면 테이블 목록"),
                "contains", Schemas.string("테이블 목록에서 이름에 이 글자가 들어간 것만 (대소문자 무시)")), List.of("datasource"));
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String applicationId = principal.applicationId();
        if(!settingService.get(applicationId).isSchemaEnabled()) {
            throw new McpToolException("이 애플리케이션은 테이블 스키마 조회를 끄고 있습니다 (콘솔 Setting > AI 연결). 테이블과 컬럼은 사용자에게 확인하세요.");
        }

        String datasource = arguments.path("datasource").asText("").trim();
        if(datasource.isEmpty()) {
            throw new McpToolException("datasource 를 넣어주세요. 이름은 list_datasources 로 확인합니다.");
        }
        DataSourceDatabaseMeta meta = databaseRepository.findByApplicationIdAndDataSourceName(applicationId, datasource)
                .orElseThrow(() -> new McpToolException("데이터베이스 데이터소스 '" + datasource + "' 가 이 애플리케이션에 없습니다. 이름은 list_datasources 로 확인합니다."));
        DataSource dataSource = DataSourceDatabaseRegister.getDataSource(LookupKey.generateKey(applicationId, datasource));
        if(dataSource == null) {
            throw new McpToolException("데이터소스 '" + datasource + "' 가 연결되어 있지 않습니다. 콘솔에서 데이터소스를 갱신해야 합니다.");
        }

        String table = arguments.path("table").asText("").trim();
        try {
            if(table.isEmpty()) {
                return tables(meta, dataSource, arguments.path("contains").asText("").trim());
            }
            return columns(meta, dataSource, table);
        }
        catch (SQLException e) {
            throw new McpToolException("데이터베이스 메타데이터를 읽지 못했습니다: " + e.getMessage());
        }
    }

    private McpToolResult tables(DataSourceDatabaseMeta meta, DataSource dataSource, String contains) throws SQLException {
        if(contains.length() > MAX_CONTAINS_LENGTH) {
            throw new McpToolException("contains 는 " + MAX_CONTAINS_LENGTH + "자까지 쓸 수 있습니다.");
        }
        int limit = properties.maxTables();
        List<String> names = TableSchemaReader.readTables(meta.getDatabaseKind(), dataSource, contains.isEmpty() ? null : contains, limit);
        boolean truncated = names.size() > limit;

        StringBuilder out = new StringBuilder("# `").append(meta.getDataSourceName()).append("` 테이블")
                .append(contains.isEmpty() ? "" : " ('" + contains + "' 포함)").append("\n\n");
        names.stream().limit(limit).forEach(name -> out.append("- `").append(name).append("`\n"));
        if(names.isEmpty()) {
            out.append("(없음)\n");
        }
        if(truncated) {
            out.append("\n... ").append(limit).append("개까지만 보여준다. contains 로 좁혀 다시 부르세요.\n");
        }
        return McpToolResult.text(out.toString());
    }

    private McpToolResult columns(DataSourceDatabaseMeta meta, DataSource dataSource, String table) throws SQLException {
        if(!TABLE_NAME.matcher(table).matches()) {
            throw new McpToolException("테이블 이름 '" + table + "' 를 쓸 수 없습니다. 스키마/DB 를 붙이지 않은 테이블 이름만 넣으세요 (영문, 숫자, _, $, #).");
        }
        List<ColumnSchema> columns = TableSchemaReader.readColumns(meta.getDatabaseKind(), dataSource, table);
        if(columns.isEmpty()) {
            throw new McpToolException("데이터소스 '" + meta.getDataSourceName() + "' 에 테이블 '" + table + "' 가 없습니다. 목록은 table 없이 불러 확인합니다.");
        }

        StringBuilder out = new StringBuilder("# `").append(meta.getDataSourceName()).append("`.`").append(table).append("` 컬럼\n\n");
        out.append("| 컬럼 | DB 타입 | 컬럼 유형(ColumnType) | PK | 설명 |\n|---|---|---|---|---|\n");
        for(ColumnSchema column : columns) {
            out.append("| `").append(column.getColumnName()).append("` | ").append(column.getDataType())
                    .append(" | ").append(column.getColumnType())
                    .append(" | ").append(Boolean.TRUE.equals(column.getPrimaryKey()) ? "Y" : "")
                    .append(" | ").append(column.getComment() == null ? "" : column.getComment().replace("|", "\\|").replace("\n", " "))
                    .append(" |\n");
        }
        return McpToolResult.text(out.toString());
    }
}
