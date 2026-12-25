package com.prometis.appbuilder.mcp;

import com.prometis.appbuilder.mcp.token.McpException;
import com.prometis.appbuilder.mcp.token.McpSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 플랫폼 콘솔: 애플리케이션별 AI 연결(베타) 허용 (/console/api/mcp/application). PlatformConsoleSecurityFilter 가 플랫폼 관리자만 들여보낸다.
 */
@RestController
@RequestMapping("/console/api/mcp/application")
@RequiredArgsConstructor
public class McpPlatformRestController {
    private final McpSettingService settingService;

    public record EnabledRequest(Boolean enabled) {
    }

    @GetMapping("")
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(settingService.applications());
    }

    @PutMapping("/{applicationId}")
    public ResponseEntity<?> change(@PathVariable("applicationId") String applicationId, @RequestBody EnabledRequest request) {
        try {
            boolean enabled = Boolean.TRUE.equals(request.enabled());
            settingService.changeEnabled(applicationId, enabled);
            return ResponseEntity.ok(Map.of("applicationId", applicationId, "enabled", enabled));
        }
        catch (McpException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("message", e.getMessage()));
        }
    }
}
