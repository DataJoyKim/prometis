package com.prometis.appbuilder.ai.llm;

import java.util.Map;

/**
 * @param inputSchema JSON Schema (type: object)
 */
public record LlmTool(String name, String description, Map<String, Object> inputSchema) {
}
