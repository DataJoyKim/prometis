package com.prometis.appbuilder.mcp.tool;

import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class McpToolRegistry {
    private final Map<String, McpTool> tools = new LinkedHashMap<>();

    public McpToolRegistry(List<McpTool> tools) {
        tools.stream()
                .sorted(Comparator.comparing(McpTool::name))
                .forEach(tool -> {
                    if(this.tools.put(tool.name(), tool) != null) {
                        throw new IllegalStateException("MCP 도구 이름이 겹칩니다: " + tool.name());
                    }
                });
    }

    public Optional<McpTool> find(String name) {
        return Optional.ofNullable(name == null ? null : tools.get(name));
    }

    public Collection<McpTool> all() {
        return tools.values();
    }
}
