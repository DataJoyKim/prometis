package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.datasource.ConnectValidation;
import com.prometis.appbuilder.app.datasource.DataSourceRegisterException;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServer;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServerRegister;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServerValidator;
import com.prometis.appbuilder.console.app.repository.ConsoleRestServerRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController("console.RestServerRestController")
@RequestMapping("/{applicationId}/console/api/datasource/rest-server")
public class RestServerRestController {
    @Autowired
    private ConsoleRestServerRepository restServerRepository;
    @Autowired
    private DataSourceRestServerValidator dataSourceRestServerValidator;

    @GetMapping("")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId) {
        List<DataSourceRestServer> results = restServerRepository.findByApplicationId(applicationId);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        DataSourceRestServer results = restServerRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @PostMapping("")
    public ResponseEntity<?> createRestServer(@PathVariable("applicationId") String applicationId, @RequestBody Map<String,Object> params) {
        restServerRepository.insert(
                applicationId,
                (String) params.get("dataSourceName"),
                (String) params.get("displayName"),
                (String) params.get("note"),
                (String) params.get("baseUrl"),
                Integer.valueOf((String) params.get("connectTimeout")),
                Integer.valueOf((String) params.get("connectRequestTimeout")),
                Integer.valueOf((String) params.get("connectionMaxTotal")),
                Integer.valueOf((String) params.get("connectionDefaultMaxPerRoute"))
        );

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateRestServer(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id,
            @RequestBody Map<String,Object> params
    ) {
        DataSourceRestServer metadata = restServerRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        String previousName = metadata.getDataSourceName();
        String newName = (String) params.get("dataSourceName");

        restServerRepository.update(
                metadata.getId(),
                (String) params.get("dataSourceName"),
                (String) params.get("displayName"),
                (String) params.get("note"),
                (String) params.get("baseUrl"),
                Integer.valueOf((String) params.get("connectTimeout")),
                Integer.valueOf((String) params.get("connectRequestTimeout")),
                Integer.valueOf((String) params.get("connectionMaxTotal")),
                Integer.valueOf((String) params.get("connectionDefaultMaxPerRoute"))
        );

        // 이름을 바꾸면 옛 이름의 클라이언트는 더 이상 찾을 수 없으므로 닫는다. 새 이름은 [갱신] 해야 연결된다
        if(previousName != null && !previousName.equals(newName)) {
            DataSourceRestServerRegister.unregister(applicationId, previousName);
        }

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteRestServer(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceRestServer dataSource = restServerRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        restServerRepository.deleteById(dataSource.getId());
        DataSourceRestServerRegister.unregister(applicationId, dataSource.getDataSourceName());

        return new ResponseEntity<>(HttpStatus.OK);
    }

    @PostMapping("/{id}/refresh")
    public ResponseEntity<?> refreshDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceRestServer metadata = restServerRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        DataSourceRestServerRegister.registry(metadata);

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }
    @GetMapping("/{id}/connect-valid")
    public ResponseEntity<?> validConnectDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceRestServer metadata = restServerRepository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        ConnectValidation validate = dataSourceRestServerValidator.validateConnect(metadata, DataSourceRestServerRegister.getDataSourceMap());

        return new ResponseEntity<>(validate, HttpStatus.OK);
    }

    @GetMapping("/summary")
    public ResponseEntity<?> getDataSourceSummary(@PathVariable("applicationId") String applicationId) {
        List<DataSourceRestServer> metadata = restServerRepository.findByApplicationId(applicationId);

        // RestClient 객체를 그대로 내보내지 않고 상태 숫자만 준다
        List<Map<String, Object>> results = new ArrayList<>();
        for(DataSourceRestServer meta : metadata) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("dataSourceName", meta.getDataSourceName());
            row.put("displayName", meta.getDisplayName());
            row.put("baseUrl", meta.getBaseUrl());
            row.putAll(DataSourceRestServerRegister.status(applicationId, meta.getDataSourceName()));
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
