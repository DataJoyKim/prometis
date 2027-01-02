package com.prometis.appbuilder.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.ai.AiProperties;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Google Gemini (OpenAI 호환 Chat Completions).
 * 도구 호출에 딸려 오는 사고 서명(extra_content)을 다시 보내야 하므로 모르는 필드도 받은 그대로 돌려준다.
 */
@Component
public class GeminiLlmClient implements LlmClient {
    private static final Pattern OTHER_MODEL = Pattern.compile(".*(embedding|tts|image|live|audio|omni|robotics|computer-use).*");

    private final ObjectMapper objectMapper;
    private final SseHttp http;

    public GeminiLlmClient(AiProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.http = new SseHttp(LlmProvider.GEMINI, properties.geminiBaseUrl(), objectMapper);
    }

    @Override
    public LlmProvider provider() {
        return LlmProvider.GEMINI;
    }

    @Override
    public List<String> listModels(String apiKey) {
        return http.models(apiKey, id -> id.startsWith("gemini-") && !OTHER_MODEL.matcher(id).matches());
    }

    @Override
    public LlmSession open(LlmRequest request) {
        return new Session(request);
    }

    private class Session implements LlmSession {
        private final String apiKey;
        private final ObjectNode payload;
        private final ArrayNode messages;

        Session(LlmRequest request) {
            this.apiKey = request.apiKey();
            this.payload = objectMapper.createObjectNode().put("model", request.model()).put("stream", true);
            payload.putObject("stream_options").put("include_usage", true);
            ArrayNode tools = payload.putArray("tools");
            for(LlmTool tool : request.tools()) {
                tools.addObject().put("type", "function").putObject("function")
                        .put("name", tool.name()).put("description", tool.description())
                        .set("parameters", objectMapper.valueToTree(tool.inputSchema()));
            }
            this.messages = payload.putArray("messages");
            messages.addObject().put("role", "system").put("content", request.system());
            request.history().forEach(turn -> messages.addObject().put("role", turn.user() ? "user" : "assistant").put("content", turn.text()));
        }

        @Override
        public LlmReply sendUser(String text, Consumer<String> onText) {
            messages.addObject().put("role", "user").put("content", text);
            return send(onText);
        }

        @Override
        public LlmReply sendToolResults(List<LlmToolResult> results, Consumer<String> onText) {
            for(LlmToolResult result : results) {
                messages.addObject().put("role", "tool").put("tool_call_id", result.callId())
                        .put("content", result.error() ? "ERROR: " + result.content() : result.content());
            }
            return send(onText);
        }

        private LlmReply send(Consumer<String> onText) {
            StringBuilder text = new StringBuilder();
            List<ObjectNode> calls = new ArrayList<>();
            String[] finish = new String[1];
            long[] usage = new long[2];

            http.stream("/chat/completions", apiKey, payload, event -> {
                if(event.has("error")) {
                    throw new LlmException(LlmProvider.GEMINI.label() + ": " + event.path("error").path("message").asText("응답을 만들지 못했습니다."));
                }
                if(event.path("usage").isObject()) {
                    usage[0] = event.path("usage").path("prompt_tokens").asLong();
                    usage[1] = event.path("usage").path("completion_tokens").asLong();
                }
                JsonNode choice = event.path("choices").path(0);
                String part = choice.path("delta").path("content").asText("");
                if(!part.isEmpty()) {
                    text.append(part);
                    onText.accept(part);
                }
                for(JsonNode call : choice.path("delta").path("tool_calls")) {
                    merge(calls, call);
                }
                if(choice.path("finish_reason").isTextual()) {
                    finish[0] = choice.path("finish_reason").asText();
                }
            });
            if(finish[0] == null) {
                throw new LlmException(LlmProvider.GEMINI.label() + ": 응답이 중간에 끊겼습니다. 다시 시도해주세요.");
            }

            List<LlmToolCall> toolCalls = new ArrayList<>();
            ObjectNode message = messages.addObject().put("role", "assistant").put("content", text.toString());
            if(!calls.isEmpty()) {
                ArrayNode array = message.putArray("tool_calls");
                calls.forEach(call -> {
                    call.remove("index");
                    array.add(call);
                    toolCalls.add(new LlmToolCall(call.path("id").asText(), call.path("function").path("name").asText(),
                            http.readArguments(call.path("function").path("arguments").asText())));
                });
            }

            LlmReply.Stop stop = switch (finish[0]) {
                case "length" -> LlmReply.Stop.LENGTH;
                case "content_filter" -> LlmReply.Stop.REFUSED;
                // 도구를 부르고도 stop 으로 끝났다고 알리는 경우가 있다
                default -> toolCalls.isEmpty() ? LlmReply.Stop.END : LlmReply.Stop.TOOLS;
            };
            return new LlmReply(text.toString(), stop == LlmReply.Stop.TOOLS ? toolCalls : List.of(), stop, usage[0], usage[1]);
        }

        // 조각으로 나뉘어 온 도구 호출을 합친다. 인자만 이어 붙이고 나머지 필드(extra_content 등)는 그대로 둔다.
        // 새 id 가 오면 새 호출이고(여러 호출의 index 가 모두 0 일 수 있다), id 가 없으면 index 가 같은 마지막 호출에 잇는다
        private void merge(List<ObjectNode> calls, JsonNode delta) {
            String id = delta.path("id").asText("");
            ObjectNode call = null;
            for(ObjectNode candidate : calls) {
                boolean same = id.isEmpty()
                        ? !delta.has("index") || candidate.path("index").asInt() == delta.path("index").asInt()
                        : candidate.path("id").asText().equals(id);
                if(same) {
                    call = candidate;
                }
            }
            if(call == null) {
                call = objectMapper.createObjectNode().put("id", id.isEmpty() ? "call_" + UUID.randomUUID() : id).put("type", "function");
                call.putObject("function").put("name", delta.path("function").path("name").asText("")).put("arguments", "");
                calls.add(call);
            }
            ObjectNode function = (ObjectNode) call.get("function");
            function.put("arguments", function.path("arguments").asText() + delta.path("function").path("arguments").asText(""));
            for(Iterator<Map.Entry<String, JsonNode>> fields = delta.fields(); fields.hasNext(); ) {
                Map.Entry<String, JsonNode> field = fields.next();
                if(!call.has(field.getKey())) {
                    call.set(field.getKey(), field.getValue());
                }
            }
        }

        @Override
        public void close() {
        }
    }
}
