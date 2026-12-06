package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.datasource.ConnectValidation;
import com.prometis.appbuilder.app.datasource.filestorage.*;
import com.prometis.appbuilder.app.executor.file.StorageType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController("console.FileStorageRestController")
@RequestMapping("/{applicationId}/console/api/datasource/file-storage")
public class FileStorageRestController {
    @Autowired
    private DataSourceFileStorageRepository repository;
    @Autowired
    private DataSourceFileStorageValidator dataSourceFileStorageValidator;

    @GetMapping("")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId) {
        List<DataSourceFileStorage> results = repository.findByApplicationId(applicationId);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        DataSourceFileStorage results = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @PostMapping("")
    public ResponseEntity<?> create(@PathVariable("applicationId") String applicationId, @RequestBody Map<String,Object> params) {
        DataSourceFileStorage createData = DataSourceFileStorage.builder()
                .applicationId(applicationId)
                .dataSourceName((String) params.get("dataSourceName"))
                .displayName((String) params.get("displayName"))
                .note((String) params.get("note"))
                .storageType(StorageType.valueOf((String) params.get("storageType")))
                .options((String) params.get("options"))
                .build();

        DataSourceFileStorage resultData = repository.save(createData);

        return new ResponseEntity<>(resultData, HttpStatus.OK);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id,
            @RequestBody Map<String,Object> params
    ) {
        DataSourceFileStorage metadata = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        String previousName = metadata.getDataSourceName();

        metadata.update(
                (String) params.get("dataSourceName"),
                (String) params.get("displayName"),
                (String) params.get("note"),
                StorageType.valueOf((String) params.get("storageType")),
                (String) params.get("options")
        );

        DataSourceFileStorage resultData = repository.save(metadata);

        // 이름을 바꾸면 옛 이름으로 등록된 것은 더 이상 쓰지 않는다. 새 이름은 [갱신] 해야 반영된다
        if(previousName != null && !previousName.equals(resultData.getDataSourceName())) {
            DataSourceFileStorageRegister.unregister(applicationId, previousName);
        }

        return new ResponseEntity<>(resultData, HttpStatus.OK);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceFileStorage dataSource = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        repository.deleteById(dataSource.getId());
        DataSourceFileStorageRegister.unregister(applicationId, dataSource.getDataSourceName());

        return new ResponseEntity<>(HttpStatus.OK);
    }

    @PostMapping("/{id}/refresh")
    public ResponseEntity<?> refreshDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceFileStorage metadata = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        try {
            DataSourceFileStorageRegister.registry(metadata);
        }
        catch (FileStorageCreationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return ResponseEntity.badRequest().body(Map.of("message",
                    "설정값으로 만들 수 없어 반영하지 않았습니다. 기존 설정을 그대로 씁니다." + (cause.getMessage() == null ? "" : " (" + cause.getMessage() + ")")));
        }

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }

    @GetMapping("/{id}/connect-valid")
    public ResponseEntity<?> validConnectDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        DataSourceFileStorage metadata = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        ConnectValidation validate = dataSourceFileStorageValidator.validateConnect(metadata, DataSourceFileStorageRegister.getDataSourceMap());

        return new ResponseEntity<>(validate, HttpStatus.OK);
    }
}
