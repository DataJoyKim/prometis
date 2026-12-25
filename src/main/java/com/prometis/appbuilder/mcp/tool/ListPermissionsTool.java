package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.app.security.permission.Permission;
import com.prometis.appbuilder.app.security.permission.PermissionRepository;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 이 애플리케이션의 권한 코드와 이름. 누가 어떤 권한을 가졌는지(사용자, 그룹)는 돌려주지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ListPermissionsTool implements McpTool {
    private final PermissionRepository permissionRepository;

    @Override
    public String name() {
        return "list_permissions";
    }

    @Override
    public String title() {
        return "권한 코드 목록";
    }

    @Override
    public String description() {
        return "이 애플리케이션의 권한 코드와 이름. 워크플로우·메뉴의 permissions 에 쓸 코드를 확인한다. "
                + "워크플로우는 VALID_PASS(로그인한 누구나)도 쓸 수 있지만 메뉴는 여기 있는 코드만 쓴다. 사용자와 그룹 정보는 돌려주지 않는다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(), List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        List<Permission> permissions = permissionRepository.findByApplicationId(principal.applicationId()).stream()
                .sorted(Comparator.comparing(Permission::getCode))
                .toList();

        StringBuilder out = new StringBuilder("# ").append(principal.applicationId()).append(" 권한 코드\n\n");
        permissions.forEach(permission -> out.append("- `").append(permission.getCode()).append("` : ")
                .append(permission.getName() == null ? "" : permission.getName()).append("\n"));
        if(permissions.isEmpty()) {
            out.append("(없음) 권한은 콘솔 Security 에서 만든다.\n");
        }
        out.append("\n워크플로우 permissions 에는 `VALID_PASS` (로그인한 누구나) 도 쓸 수 있다.\n");
        return McpToolResult.text(out.toString());
    }
}
