package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.datasource.ConnectValidation;
import com.prometis.appbuilder.app.datasource.notification.*;
import com.prometis.appbuilder.app.executor.notification.NotificationType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController("console.NotificationProviderRestController")
@RequestMapping("/{applicationId}/console/api/datasource/notification")
public class NotificationProviderRestController {
    @Autowired
    private NotificationProviderRepository repository;
    @Autowired
    private NotificationValidator notificationValidator;

    @GetMapping("")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId) {
        List<NotificationProvider> results = repository.findByApplicationId(applicationId);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        NotificationProvider results = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @PostMapping("")
    public ResponseEntity<?> create(@PathVariable("applicationId") String applicationId, @RequestBody Map<String,Object> params) {
        NotificationProvider createData = NotificationProvider.builder()
                .applicationId(applicationId)
                .dataSourceName((String) params.get("dataSourceName"))
                .displayName((String) params.get("displayName"))
                .note( (String) params.get("note"))
                .type(NotificationType.valueOf((String) params.get("type")))
                .options((String) params.get("options"))
                .build();

        NotificationProvider resultData = repository.save(createData);

        return new ResponseEntity<>(resultData, HttpStatus.OK);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateRestServer(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id,
            @RequestBody Map<String,Object> params
    ) {
        NotificationProvider metadata = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        String previousName = metadata.getDataSourceName();

        metadata.update(
                (String) params.get("dataSourceName"),
                (String) params.get("displayName"),
                (String) params.get("note"),
                NotificationType.valueOf((String) params.get("type")),
                (String) params.get("options")
        );

        NotificationProvider resultData = repository.save(metadata);

        // 이름을 바꾸면 옛 이름으로 등록된 것은 더 이상 쓰지 않는다. 새 이름은 [갱신] 해야 반영된다
        if(previousName != null && !previousName.equals(resultData.getDataSourceName())) {
            DataSourceNotificationRegister.unregister(applicationId, previousName);
        }

        return new ResponseEntity<>(resultData, HttpStatus.OK);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        NotificationProvider dataSource = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        repository.deleteById(dataSource.getId());
        DataSourceNotificationRegister.unregister(applicationId, dataSource.getDataSourceName());

        return new ResponseEntity<>(HttpStatus.OK);
    }

    @PostMapping("/{id}/refresh")
    public ResponseEntity<?> refreshDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        NotificationProvider metadata = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        try {
            DataSourceNotificationRegister.registry(metadata);
        }
        catch (NotificationCreationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return ResponseEntity.badRequest().body(Map.of("message",
                    "설정값으로 만들 수 없어 반영하지 않았습니다. 기존 설정을 그대로 씁니다." + (cause.getMessage() == null ? "" : " (" + cause.getMessage() + ")")));
        }

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);
    }

    @GetMapping("/{id}/connect-valid")
    public ResponseEntity<?> validConnectDataSource(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id
    ) {
        NotificationProvider metadata = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        ConnectValidation validate = notificationValidator.validateConnect(metadata, DataSourceNotificationRegister.getDataSourceMap());

        return new ResponseEntity<>(validate, HttpStatus.OK);
    }
}
