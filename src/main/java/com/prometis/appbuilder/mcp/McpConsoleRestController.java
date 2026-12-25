package com.prometis.appbuilder.mcp;

import com.prometis.appbuilder.mcp.log.McpCallLog;
import com.prometis.appbuilder.mcp.log.McpCallLogRepository;
import com.prometis.appbuilder.mcp.token.*;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;
import com.prometis.appbuilder.security.exception.SecurityBusinessException;
import com.prometis.appbuilder.security.service.AuthenticationService;
import com.prometis.appbuilder.security.token.TokenCookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 애플리케이션 콘솔 MCP (/{applicationId}/console/api/mcp).
 * 콘솔 필터가 애플리케이션 관리자(또는 플랫폼 관리자)만 들여보내고, MCP 켜기/끄기, 스키마 조회 허용, 토큰 발급·폐기는 그중 애플리케이션 관리자만 할 수 있다.
 */
@RestController
@RequestMapping("/{applicationId}/console/api/mcp")
@RequiredArgsConstructor
public class McpConsoleRestController {
    private static final int RECENT_LOG_SIZE = 50;

    private final McpTokenService tokenService;
    private final McpSettingService settingService;
    private final McpCallLogRepository callLogRepository;
    private final AuthenticationService authenticationService;
    private final McpProperties properties;

    public record IssueRequest(String name, List<String> scopes, Integer days) {
    }

    public record EnabledRequest(Boolean enabled) {
    }

    @GetMapping("/setting")
    public ResponseEntity<?> setting(@PathVariable("applicationId") String applicationId, HttpServletRequest request) {
        McpApplicationSetting setting = settingService.get(applicationId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", setting.isEnabled());
        body.put("schemaEnabled", setting.isSchemaEnabled());
        body.put("endpoint", origin(request) + "/mcp");
        body.put("tokenDefaultDays", properties.tokenDefaultDays());
        body.put("tokenMaxDays", properties.tokenMaxDays());
        body.put("scopes", Arrays.stream(McpScope.values()).map(McpScope::code).toList());
        return ResponseEntity.ok(body);
    }

    // MCP 사용 켜기/끄기. 끄면 이미 발급한 토큰도 바로 멈춘다 (토큰은 지우지 않으므로 다시 켜면 유효기간 안의 토큰은 다시 쓸 수 있다)
    @PutMapping("/setting/enabled")
    public ResponseEntity<?> changeEnabled(@PathVariable("applicationId") String applicationId, @RequestBody EnabledRequest request, HttpServletRequest httpRequest) {
        return handle(() -> {
            tokenService.requireAppAdmin(applicationId, userId(httpRequest));
            McpApplicationSetting saved = settingService.changeEnabled(applicationId, Boolean.TRUE.equals(request.enabled()));
            return Map.of("enabled", saved.isEnabled());
        });
    }

    @PutMapping("/setting/schema")
    public ResponseEntity<?> changeSchema(@PathVariable("applicationId") String applicationId, @RequestBody EnabledRequest request, HttpServletRequest httpRequest) {
        return handle(() -> {
            tokenService.requireAppAdmin(applicationId, userId(httpRequest));
            McpApplicationSetting saved = settingService.changeSchemaEnabled(applicationId, !Boolean.FALSE.equals(request.enabled()));
            return Map.of("schemaEnabled", saved.isSchemaEnabled());
        });
    }

    @GetMapping("/token")
    public ResponseEntity<?> tokens(@PathVariable("applicationId") String applicationId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for(McpToken token : tokenService.list(applicationId)) {
            rows.add(view(token));
        }
        return ResponseEntity.ok(rows);
    }

    @PostMapping("/token")
    public ResponseEntity<?> issue(@PathVariable("applicationId") String applicationId, @RequestBody IssueRequest request, HttpServletRequest httpRequest) {
        return handle(() -> {
            McpTokenService.IssuedToken issued = tokenService.issue(applicationId, userId(httpRequest), request.name(), request.scopes(), request.days());
            Map<String, Object> body = view(issued.saved());
            // 원문은 이 응답에서 한 번만 보여준다
            body.put("token", issued.token());
            return body;
        });
    }

    @DeleteMapping("/token/{id}")
    public ResponseEntity<?> revoke(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id, HttpServletRequest httpRequest) {
        return handle(() -> {
            tokenService.requireAppAdmin(applicationId, userId(httpRequest));
            tokenService.revoke(applicationId, id);
            return Map.of();
        });
    }

    @GetMapping("/log")
    public ResponseEntity<?> recentLogs(@PathVariable("applicationId") String applicationId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for(McpCallLog log : callLogRepository.findByApplicationIdOrderByIdDesc(applicationId, PageRequest.of(0, RECENT_LOG_SIZE))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("calledAt", log.getCalledAt());
            row.put("tokenId", log.getTokenId());
            row.put("method", log.getMethod());
            row.put("toolName", log.getToolName());
            row.put("result", log.getResult());
            row.put("message", log.getMessage());
            row.put("clientIp", log.getClientIp());
            row.put("durationMs", log.getDurationMs());
            rows.add(row);
        }
        return ResponseEntity.ok(rows);
    }

    private static Map<String, Object> view(McpToken token) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", token.getId());
        row.put("name", token.getName());
        row.put("tokenPrefix", token.getTokenPrefix());
        row.put("scopes", token.scopeSet().stream().map(McpScope::code).toList());
        row.put("issuerUserId", token.getIssuerUserId());
        row.put("createdAt", token.getCreatedAt());
        row.put("expiresAt", token.getExpiresAt());
        row.put("lastUsedAt", token.getLastUsedAt());
        return row;
    }

    private Long userId(HttpServletRequest request) {
        try {
            AuthenticatedUser user = authenticationService.authentication(TokenCookie.resolveAccessToken(request));
            return user.getUserId();
        }
        catch (SecurityBusinessException e) {
            throw McpException.unauthorized("로그인이 필요합니다.");
        }
    }

    private static ResponseEntity<?> handle(java.util.function.Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        }
        catch (McpException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }
    }

    // 연결 안내에 보여줄 서버 주소. 프록시 뒤라면 X-Forwarded-* 를 따른다
    static String origin(HttpServletRequest request) {
        String proto = Optional.ofNullable(request.getHeader("X-Forwarded-Proto")).orElse(request.getScheme());
        String host = Optional.ofNullable(request.getHeader("X-Forwarded-Host")).orElse(request.getHeader("Host"));
        if(host == null || host.isBlank()) {
            host = request.getServerName() + ":" + request.getServerPort();
        }
        return proto.split(",")[0].trim() + "://" + host.split(",")[0].trim();
    }
}
