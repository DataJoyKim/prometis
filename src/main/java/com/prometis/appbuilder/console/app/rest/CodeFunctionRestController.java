package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.code.CodeFunction;
import com.prometis.appbuilder.app.code.CodeFunctionRepository;
import com.prometis.appbuilder.app.node.executor.CodeExecutor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 코드(CODE) 노드가 기능명으로 가리키는 코드(CodeFunction)의 콘솔 API. 워크플로우 빌더의 [상세 설정 열기] → workflow-code 화면이 쓴다.
 */
@RestController("console.CodeFunctionRestController")
@RequestMapping("/{applicationId}/console/api/code-function")
public class CodeFunctionRestController {
    @Autowired
    private CodeFunctionRepository repository;
    @Autowired
    private CodeExecutor codeExecutor;

    // 없으면 200 + 빈 본문 (화면이 새 코드로 시작한다)
    @GetMapping("")
    public ResponseEntity<?> get(@PathVariable("applicationId") String applicationId, @RequestParam(name = "codeName") String codeName) {
        Optional<CodeFunction> result = repository.findByApplicationIdAndCodeName(applicationId, codeName);
        return result.<ResponseEntity<?>>map(ResponseEntity::ok).orElseGet(() -> new ResponseEntity<>(HttpStatus.OK));
    }

    @GetMapping("/list")
    public ResponseEntity<?> list(@PathVariable("applicationId") String applicationId) {
        return ResponseEntity.ok(repository.findByApplicationId(applicationId));
    }

    /**
     * 새로 만들 때만 코드명을 받는다(생성 후에는 바꾸지 않는다: 노드와 배포 폴더가 이 이름을 가리킨다).
     */
    @PostMapping("/save")
    public ResponseEntity<?> save(@PathVariable("applicationId") String applicationId, @RequestBody Map<String, Object> params) {
        String displayName = trimToNull((String) params.get("displayName"));
        if(displayName == null) {
            return badRequest("화면노출명을 입력하세요.");
        }
        String script = (String) params.get("script");

        Object idObj = params.get("id");
        CodeFunction data;
        if(idObj == null || String.valueOf(idObj).isBlank()) {
            String codeName = trimToNull((String) params.get("codeName"));
            if(!CodeFunction.isValidName(codeName)) {
                return badRequest("코드명은 영문으로 시작하고 영문, 숫자, _, - 만 쓸 수 있습니다(100자 이하). [" + codeName + "]");
            }
            if(repository.findByApplicationIdAndCodeName(applicationId, codeName).isPresent()) {
                return badRequest("이미 있는 코드명입니다. [" + codeName + "]");
            }
            data = CodeFunction.builder()
                    .applicationId(applicationId)
                    .codeName(codeName)
                    .displayName(displayName)
                    .script(script)
                    .build();
        }
        else {
            data = repository.findById(Long.valueOf(String.valueOf(idObj)))
                    .filter(owned -> applicationId.equals(owned.getApplicationId()))
                    .orElseThrow();
            data.update(displayName, script);
        }

        return ResponseEntity.ok(repository.save(data));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        CodeFunction data = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow();

        repository.delete(data);

        return new ResponseEntity<>(HttpStatus.OK);
    }

    /**
     * 테스트 실행. 저장하지 않은 지금 스크립트를 예시 params 로 실행해 돌려준 값을 그대로 보여준다.
     * body: {script, params} — params 는 행 배열이거나 {메시지ID: 행 배열} 객체
     */
    @PostMapping("/test")
    public ResponseEntity<?> test(@PathVariable("applicationId") String applicationId, @RequestBody Map<String, Object> params) {
        CodeExecutor.CodeRunResult run = codeExecutor.run((String) params.get("script"), params.get("params"));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", run.success());
        response.put("result", run.result());
        response.put("error", run.error());
        return ResponseEntity.ok(response);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ResponseEntity<?> badRequest(String message) {
        return new ResponseEntity<>(Map.of("message", message), HttpStatus.BAD_REQUEST);
    }
}
