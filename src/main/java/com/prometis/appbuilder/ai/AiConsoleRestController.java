package com.prometis.appbuilder.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.util.RawValue;
import com.prometis.appbuilder.ai.chat.*;
import com.prometis.appbuilder.ai.document.AiDocument;
import com.prometis.appbuilder.ai.document.DocumentTextExtractor;
import com.prometis.appbuilder.ai.llm.LlmException;
import com.prometis.appbuilder.ai.llm.LlmProvider;
import com.prometis.appbuilder.ai.setting.AiSetting;
import com.prometis.appbuilder.ai.setting.AiSettingService;
import com.prometis.appbuilder.console.app.deploy.DeployException;
import com.prometis.appbuilder.mcp.preview.ViewPreviewService;
import com.prometis.appbuilder.mcp.tool.McpToolException;
import com.prometis.appbuilder.security.exception.SecurityBusinessException;
import com.prometis.appbuilder.security.service.AuthenticationService;
import com.prometis.appbuilder.security.token.TokenCookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

/**
 * 화면빌더 AI Chat (/{applicationId}/console/api/ai). 콘솔 필터가 콘솔 사용자만 들여보내고, 설정은 그중 애플리케이션 관리자만 바꾼다.
 * 대화와 초안은 화면 + 로그인 사용자마다 따로다.
 */
@RestController
@RequestMapping("/{applicationId}/console/api/ai")
@RequiredArgsConstructor
public class AiConsoleRestController {
    private final AiSettingService settingService;
    private final AiChatService chatService;
    private final AiDraftService draftService;
    private final ViewPreviewService previewService;
    private final AuthenticationService authenticationService;
    private final ObjectMapper objectMapper;
    private final AiProperties properties;

    public record SettingRequest(String provider, String model, String apiKey, Boolean temporaryOnly) {
    }

    public record RetentionRequest(String objectCode, Boolean temporary) {
    }

    public record ChatRequest(String objectCode, String message) {
    }

    public record ApplyRequest(String objectCode, String version, Boolean force) {
    }

    public record ObjectRequest(String objectCode) {
    }

    @GetMapping("/setting")
    public Map<String, Object> setting(@PathVariable("applicationId") String applicationId, HttpServletRequest request) {
        AiSetting setting = settingService.find(applicationId).orElse(null);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("configured", setting != null);
        body.put("provider", setting == null ? null : setting.getProvider());
        body.put("model", setting == null ? null : setting.getModel());
        body.put("keyHint", setting == null ? null : setting.getKeyHint());
        body.put("temporaryOnly", setting != null && setting.isTemporaryOnly());
        body.put("retentionDays", properties.conversationRetentionDays());
        body.put("temporaryMinutes", properties.temporaryRetention().toMinutes());
        body.put("maxDocumentMegabytes", properties.maxDocumentSize().toMegabytes());
        body.put("maxDocuments", properties.maxDocuments());
        body.put("documentExtensions", DocumentTextExtractor.EXTENSIONS);
        body.put("editable", settingService.isAppAdmin(applicationId, userId(request)));
        List<Map<String, Object>> providers = new ArrayList<>();
        for(LlmProvider provider : LlmProvider.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", provider.name());
            row.put("label", provider.label());
            row.put("defaultModel", provider.defaultModel());
            providers.add(row);
        }
        body.put("providers", providers);
        return body;
    }

    @PutMapping("/setting")
    public Map<String, Object> saveSetting(@PathVariable("applicationId") String applicationId, @RequestBody SettingRequest body, HttpServletRequest request) {
        settingService.save(applicationId, userId(request), body.provider(), body.model(), body.apiKey(), body.temporaryOnly());
        return setting(applicationId, request);
    }

    @DeleteMapping("/setting")
    public Map<String, Object> deleteSetting(@PathVariable("applicationId") String applicationId, HttpServletRequest request) {
        settingService.delete(applicationId, userId(request));
        return setting(applicationId, request);
    }

    @PostMapping("/models")
    public List<String> models(@PathVariable("applicationId") String applicationId, @RequestBody SettingRequest body, HttpServletRequest request) {
        return settingService.models(applicationId, userId(request), body.provider(), body.apiKey());
    }

    @GetMapping("/chat")
    public ObjectNode chat(@PathVariable("applicationId") String applicationId, @RequestParam("objectCode") String objectCode,
                           @RequestParam(value = "from", defaultValue = "0") long from, HttpServletRequest request) {
        AiChatService.State state = chatService.state(applicationId, objectCode, userId(request), from);
        ObjectNode body = objectMapper.createObjectNode().put("running", state.running())
                .put("temporary", state.temporary()).put("expiresInMs", state.expiresInMs());
        for(AiChatMessage message : state.messages()) {
            ObjectNode row = body.withArray("messages").addObject();
            row.put("id", message.getId()).put("role", message.getRole()).put("status", message.getStatus())
                    .put("content", message.getContent()).put("errorMessage", message.getErrorMessage())
                    .put("createdAt", message.getCreatedAt().toString())
                    .put("inputTokens", message.getInputTokens()).put("outputTokens", message.getOutputTokens());
            row.putRawValue("steps", new RawValue(message.getSteps() == null ? "[]" : message.getSteps()));
            row.putRawValue("scripts", new RawValue(message.getScripts() == null ? "[]" : message.getScripts()));
        }
        body.set("documents", objectMapper.valueToTree(state.documents()));
        AiDraftService.Inspection inspection = state.inspection();
        if(inspection != null) {
            ObjectNode draft = body.putObject("draft").put("version", inspection.version()).put("errorCount", inspection.errors().size());
            draft.set("changes", objectMapper.valueToTree(inspection.changes()));
            draft.set("issues", objectMapper.valueToTree(inspection.issues()));
            draft.set("conflicts", objectMapper.valueToTree(inspection.conflicts()));
        }
        return body;
    }

    @PostMapping("/chat")
    public Map<String, Object> send(@PathVariable("applicationId") String applicationId, @RequestBody ChatRequest body, HttpServletRequest request) {
        return Map.of("messageId", chatService.start(applicationId, body.objectCode(), userId(request), body.message()));
    }

    @PostMapping("/chat/documents")
    public AiDocument.Summary addDocument(@PathVariable("applicationId") String applicationId, @RequestParam("objectCode") String objectCode,
                                          @RequestParam("file") MultipartFile file, HttpServletRequest request) {
        return chatService.addDocument(applicationId, objectCode, userId(request), file);
    }

    @DeleteMapping("/chat/documents/{documentId}")
    public Map<String, Object> removeDocument(@PathVariable("applicationId") String applicationId, @PathVariable("documentId") Long documentId,
                                              @RequestParam("objectCode") String objectCode, HttpServletRequest request) {
        chatService.removeDocument(applicationId, objectCode, userId(request), documentId);
        return Map.of();
    }

    @PutMapping("/chat/retention")
    public Map<String, Object> retention(@PathVariable("applicationId") String applicationId, @RequestBody RetentionRequest body, HttpServletRequest request) {
        if(body.temporary() == null) {
            throw AiException.badRequest("보관 방식을 골라주세요.");
        }
        chatService.changeRetention(applicationId, body.objectCode(), userId(request), body.temporary());
        return Map.of();
    }

    @PostMapping("/chat/cancel")
    public Map<String, Object> cancel(@PathVariable("applicationId") String applicationId, @RequestBody ObjectRequest body, HttpServletRequest request) {
        chatService.cancel(applicationId, body.objectCode(), userId(request));
        return Map.of();
    }

    @DeleteMapping("/chat")
    public Map<String, Object> clear(@PathVariable("applicationId") String applicationId, @RequestParam("objectCode") String objectCode, HttpServletRequest request) {
        chatService.clear(applicationId, objectCode, userId(request));
        return Map.of();
    }

    @PostMapping("/draft/apply")
    public AiDraftService.Applied apply(@PathVariable("applicationId") String applicationId, @RequestBody ApplyRequest body, HttpServletRequest request) {
        return chatService.applyDraft(applicationId, body.objectCode(), userId(request), body.version(), Boolean.TRUE.equals(body.force()));
    }

    @DeleteMapping("/draft")
    public Map<String, Object> discard(@PathVariable("applicationId") String applicationId, @RequestParam("objectCode") String objectCode, HttpServletRequest request) {
        chatService.discardDraft(applicationId, objectCode, userId(request));
        return Map.of();
    }

    // 초안 화면을 실제 화면처럼 그려 본다. 워크플로우는 실행되지 않는다 (MCP preview_view 와 같은 미리보기)
    @PostMapping("/draft/preview")
    public Map<String, Object> preview(@PathVariable("applicationId") String applicationId, @RequestBody ObjectRequest body, HttpServletRequest request) {
        ObjectNode arguments = draftService.arguments(applicationId, chatService.draft(applicationId, body.objectCode(), userId(request)));
        ViewPreviewService.Created created = previewService.create(applicationId, arguments.put("objectCode", body.objectCode()));
        if(created.url() == null) {
            throw AiException.badRequest("화면 초안에 오류가 있어 미리볼 수 없습니다. " + created.errors().get(0).message());
        }
        return Map.of("url", created.path());
    }

    private Long userId(HttpServletRequest request) {
        try {
            return authenticationService.authentication(TokenCookie.resolveAccessToken(request)).getUserId();
        }
        catch (SecurityBusinessException e) {
            throw new AiException(401, "로그인이 필요합니다.");
        }
    }

    @ExceptionHandler(AiException.class)
    public ResponseEntity<?> handle(AiException e) {
        return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler(DeployException.class)
    public ResponseEntity<?> handle(DeployException e) {
        return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler({LlmException.class, McpToolException.class})
    public ResponseEntity<?> handle(RuntimeException e) {
        return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
    }
}
