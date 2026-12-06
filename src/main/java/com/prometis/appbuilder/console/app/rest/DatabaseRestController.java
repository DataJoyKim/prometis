package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.datasource.ConnectValidation;
import com.prometis.appbuilder.app.datasource.DataSourceRegisterException;
import com.prometis.appbuilder.app.datasource.LookupKey;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseMeta;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseValidator;
import com.prometis.appbuilder.app.datasource.database.DatabaseKind;
import com.prometis.appbuilder.app.datasource.database.schema.ColumnSchema;
import com.prometis.appbuilder.app.datasource.database.schema.TableSchemaReader;
import com.prometis.appbuilder.console.app.repository.ConsoleDatabaseMetaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController("console.DatabaseRestController")
@RequestMapping("/{applicationId}/console/api/datasource/database")
public class DatabaseRestController {
    @Autowired
    private ConsoleDatabaseMetaRepository databaseMetaRepository;
    @Autowired
    private DataSourceDatabaseValidator dataSourceDatabaseValidator;

    @GetMapping("")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId) {
        List<DataSourceDatabaseMeta> results = databaseMetaRepository.findByApplicationId(applicationId);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        DataSourceDatabaseMeta results = databaseMetaRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @PostMapping("")
    public ResponseEntity<?> createDatabase(@PathVariable("applicationId") String applicationId, @RequestBody Map<String,Object> params) {
        databaseMetaRepository.insert(
                applicationId,
                (String) params.get("dataSourceName"),
                (String) params.get("displayName"),
                (String) params.get("note"),
                (String) params.get("url"),
                (String) params.get("username"),
                (String) params.get("password"),
                DatabaseKind.valueOf((String) params.get("databaseKind")),
                Integer.valueOf((String) params.get("maximumPoolSize")),
                Integer.valueOf((String) params.get("minimumIdle")),
                Integer.valueOf((String) params.get("connectionTimeout")),
                Integer.valueOf((String) params.get("validationTimeout"))
        );

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateDatabase(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id,
            @RequestBody Map<String,Object> params
    ) {
        DataSourceDatabaseMeta databaseMeta = databaseMetaRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        String previousName = databaseMeta.getDataSourceName();
        String newName = (String) params.get("dataSourceName");

        databaseMetaRepository.update(
                databaseMeta.getId(),
                (String) params.get("dataSourceName"),
                (String) params.get("displayName"),
                (String) params.get("note"),
                (String) params.get("url"),
                (String) params.get("username"),
                (String) params.get("password"),
                DatabaseKind.valueOf((String) params.get("databaseKind")),
                Integer.valueOf((String) params.get("maximumPoolSize")),
                Integer.valueOf((String) params.get("minimumIdle")),
                Integer.valueOf((String) params.get("connectionTimeout")),
                Integer.valueOf((String) params.get("validationTimeout"))
        );

        // 이름을 바꾸면 옛 이름의 풀은 더 이상 찾을 수 없으므로 닫는다. 새 이름은 [갱신] 해야 연결된다
        if(previousName != null && !previousName.equals(newName)) {
            DataSourceDatabaseRegister.unregister(applicationId, previousName);
        }

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteDatabase(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceDatabaseMeta dataSource = databaseMetaRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        databaseMetaRepository.deleteById(dataSource.getId());
        DataSourceDatabaseRegister.unregister(applicationId, dataSource.getDataSourceName());

        return new ResponseEntity<>(HttpStatus.OK);
    }

    @PostMapping("/{id}/refresh")
    public ResponseEntity<?> refreshDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceDatabaseMeta metadata = databaseMetaRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        DataSourceDatabaseRegister.registry(metadata);

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }
    @GetMapping("/{id}/connect-valid")
    public ResponseEntity<?> validConnectDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceDatabaseMeta metadata = databaseMetaRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        ConnectValidation validate = dataSourceDatabaseValidator.validateConnect(metadata, DataSourceDatabaseRegister.getDataSourceMap());

        return new ResponseEntity<>(validate, HttpStatus.OK);
    }

    @GetMapping("/{dataSourceName}/table/{tableName}/columns")
    public ResponseEntity<?> getTableColumns(@PathVariable("applicationId") String applicationId, @PathVariable("dataSourceName") String dataSourceName,
            @PathVariable("tableName") String tableName
    ) {
        DataSourceDatabaseMeta metadata = databaseMetaRepository.findByApplicationIdAndDataSourceName(applicationId, dataSourceName)
                .orElseThrow(RuntimeException::new);

        DataSource dataSource = DataSourceDatabaseRegister.getDataSource(LookupKey.generateKey(applicationId, dataSourceName));
        if (dataSource == null) {
            throw new RuntimeException("초기화되지 않은 데이터소스입니다. [dataSourceName:" + dataSourceName + "]");
        }

        try {
            List<ColumnSchema> results = TableSchemaReader.readColumns(metadata.getDatabaseKind(), dataSource, tableName);

            return new ResponseEntity<>(results, HttpStatus.OK);
        }
        catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    @GetMapping("/summary")
    public ResponseEntity<?> getDataSourceSummary(@PathVariable("applicationId") String applicationId) {
        List<DataSourceDatabaseMeta> metadata = databaseMetaRepository.findByApplicationId(applicationId);

        // 풀 객체(HikariDataSource)를 그대로 내보내면 비밀번호와 설정이 실리고 getter 호출로 커넥션까지 빌려가므로 상태 숫자만 준다
        List<Map<String, Object>> results = new ArrayList<>();
        for(DataSourceDatabaseMeta meta : metadata) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("dataSourceName", meta.getDataSourceName());
            row.put("displayName", meta.getDisplayName());
            row.put("databaseKind", meta.getDatabaseKind());
            row.putAll(DataSourceDatabaseRegister.status(applicationId, meta.getDataSourceName()));
            results.add(row);
        }

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    // 갱신하지 못한 이유를 콘솔 토스트에 그대로 보여준다 (기존 연결은 그대로다)
    @ExceptionHandler(DataSourceRegisterException.class)
    public ResponseEntity<?> handleRegisterFailure(DataSourceRegisterException e) {
        return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
    }

}
