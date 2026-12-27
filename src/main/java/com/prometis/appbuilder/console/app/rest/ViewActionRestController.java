package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.view.ViewActionRepository;
import com.prometis.appbuilder.app.view.domain.ViewAction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController("console.ViewActionRestController")
@RequestMapping("/{applicationId}/console/api/action")
public class ViewActionRestController {
    @Autowired
    private ViewActionRepository repository;

    @GetMapping("")
    public ResponseEntity<?> getList(@PathVariable("applicationId") String applicationId, @RequestParam("objectCode") String objectCode) {
        List<ViewAction> viewActions = repository.findByApplicationIdAndObjectCode(applicationId, objectCode);

        return new ResponseEntity<>(viewActions, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> get(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        ViewAction results = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @PostMapping("/upsert")
    public ResponseEntity<?> upsert(@PathVariable("applicationId") String applicationId, @RequestBody Map<String,Object> params) {
        Object idObj = params.get("id");
        ViewAction data;
        if(idObj != null) {
            data = repository.findById(Long.valueOf((String) params.get("id")))
                                    .filter(owned -> applicationId.equals(owned.getApplicationId()))
                                    .orElseThrow();
            data.update(
                    (String) params.get("objectCode"),
                    (String) params.get("actionName"),
                    (String) params.get("displayName"),
                    (String) params.get("type"),
                    (String) params.get("argsName"),
                    (String) params.get("contents"),
                    (String) params.get("script")
            );
        }
        else {
            data = ViewAction.builder()
                    .applicationId(applicationId)
                    .objectCode((String) params.get("objectCode"))
                    .actionName((String) params.get("actionName"))
                    .displayName((String) params.get("displayName"))
                    .type((String) params.get("type"))
                    .argsName((String) params.get("argsName"))
                    .contents((String) params.get("contents"))
                    .script((String) params.get("script"))
                    .build();
        }

        return new ResponseEntity<>(repository.save(data), HttpStatus.OK);
    }

    /**
     * 화면이 열릴 때 실행할 액션과 순서를 통째로 저장한다. 목록에 없는 액션은 자동 실행에서 빠진다.
     */
    @Transactional
    @PutMapping("/init-order")
    public ResponseEntity<?> saveInitOrder(@PathVariable("applicationId") String applicationId, @RequestBody InitOrderRequest request) {
        if(request.objectCode() == null || request.actions() == null) {
            return badRequest("오브젝트코드와 초기 실행 액션 목록이 필요합니다.");
        }

        List<ViewAction> viewActions = repository.findByApplicationIdAndObjectCode(applicationId, request.objectCode());

        Map<Long, Integer> orders = new HashMap<>();
        for(InitOrderItem item : request.actions()) {
            if(viewActions.stream().noneMatch(action -> action.getId().equals(item.id()))) {
                return badRequest("이 화면에 없는 액션입니다. 목록을 새로고침해주세요.");
            }
            if(item.initOrder() == null || item.initOrder() < 1) {
                return badRequest("초기 실행 순서는 1 이상의 숫자여야 합니다.");
            }
            if(orders.put(item.id(), item.initOrder()) != null) {
                return badRequest("같은 액션을 두 번 지정할 수 없습니다.");
            }
        }

        viewActions.forEach(action -> action.updateInitOrder(orders.get(action.getId())));

        return new ResponseEntity<>(repository.saveAll(viewActions), HttpStatus.OK);
    }

    private static ResponseEntity<?> badRequest(String message) {
        return new ResponseEntity<>(Map.of("message", message), HttpStatus.BAD_REQUEST);
    }

    public record InitOrderRequest(String objectCode, List<InitOrderItem> actions) {
    }

    public record InitOrderItem(Long id, Integer initOrder) {
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        ViewAction savedData = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        repository.deleteById(savedData.getId());

        return new ResponseEntity<>(HttpStatus.OK);
    }
}
