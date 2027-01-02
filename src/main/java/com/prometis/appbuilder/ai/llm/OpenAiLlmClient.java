package com.prometis.appbuilder.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.ai.AiProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * OpenAI (Responses API). 최신 모델은 Chat Completions 에서 도구 호출을 지원하지 않는다.
 * 업체에 대화를 저장하지 않고(store: false) 추론 항목까지 받은 그대로 다시 보낸다.
 */
@Component
public class OpenAiLlmClient implements LlmClient {
    private static final Pattern CHAT_MODEL = Pattern.compile("(gpt-|o\\d).*");
    private static final Pattern OTHER_MODEL = Pattern.compile(".*(audio|realtime|image|transcribe|tts|search|embedding|instruct|moderation).*");

    private final ObjectMapper objectMapper;
    private final SseHttp http;

    public OpenAiLlmClient(AiProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.http = new SseHttp(LlmProvider.OPENAI, properties.openaiBaseUrl(), objectMapper);
    }

    @Override
    public LlmProvider provider() {
        return LlmProvider.OPENAI;
    }

    @Override
    public List<String> listModels(String apiKey) {
        return http.models(apiKey, id -> CHAT_MODEL.matcher(id).matches() && !OTHER_MODEL.matcher(id).matches());
    }

    @Override
    public LlmSession open(LlmRequest request) {
        return new Session(request);
    }

    private class Session implements LlmSession {
        private final String apiKey;
        private final ObjectNode payload;
        private final ArrayNode input;

        Session(LlmRequest request) {
            this.apiKey = request.apiKey();
            this.payload = objectMapper.createObjectNode()
                    .put("model", request.model())
                    .put("instructions", request.system())
                    .put("store", false)
                    .put("stream", true);
            ArrayNode tools = payload.putArray("tools");
            for(LlmTool tool : request.tools()) {
                tools.addObject().put("type", "function").put("name", tool.name()).put("description", tool.description())
                        // 형식이 자유로운 인자(mocks 등)가 있어 strict 를 쓸 수 없다
                        .put("strict", false)
                        .set("parameters", objectMapper.valueToTree(tool.inputSchema()));
            }
            this.input = payload.putArray("input");
            request.history().forEach(turn -> input.addObject().put("role", turn.user() ? "user" : "assistant").put("content", turn.text()));
        }

        @Override
        public LlmReply sendUser(String text, Consumer<String> onText) {
            input.addObject().put("role", "user").put("content", text);
            return send(onText);
        }

        @Override
        public LlmReply sendToolResults(List<LlmToolResult> results, Consumer<String> onText) {
            for(LlmToolResult result : results) {
                input.addObject().put("type", "function_call_output").put("call_id", result.callId())
                        .put("output", result.error() ? "ERROR: " + result.content() : result.content());
            }
            return send(onText);
        }

        private LlmReply send(Consumer<String> onText) {
            JsonNode[] completed = new JsonNode[1];
            http.stream("/responses", apiKey, payload, event -> {
                switch (event.path("type").asText()) {
                    case "response.output_text.delta" -> onText.accept(event.path("delta").asText());
                    case "response.completed", "response.incomplete" -> completed[0] = event.path("response");
                    case "response.failed" -> throw failed(event.path("response").path("error"));
                    case "error" -> throw failed(event.has("error") ? event.path("error") : event);
                    default -> { }
                }
            });
            JsonNode response = completed[0];
            if(response == null) {
                throw new LlmException(LlmProvider.OPENAI.label() + ": 응답이 중간에 끊겼습니다. 다시 시도해주세요.");
            }

            StringBuilder text = new StringBuilder();
            List<LlmToolCall> calls = new ArrayList<>();
            boolean refused = false;
            for(JsonNode item : response.path("output")) {
                input.add(item);
                if("function_call".equals(item.path("type").asText())) {
                    calls.add(new LlmToolCall(item.path("call_id").asText(), item.path("name").asText(), http.readArguments(item.path("arguments").asText())));
                }
                for(JsonNode content : item.path("type").asText().equals("message") ? item.path("content") : objectMapper.createArrayNode()) {
                    refused |= "refusal".equals(content.path("type").asText());
                    text.append(content.path("text").asText(""));
                }
            }

            LlmReply.Stop stop = "incomplete".equals(response.path("status").asText())
                    ? ("content_filter".equals(response.path("incomplete_details").path("reason").asText()) ? LlmReply.Stop.REFUSED : LlmReply.Stop.LENGTH)
                    : !calls.isEmpty() ? LlmReply.Stop.TOOLS
                    : refused ? LlmReply.Stop.REFUSED : LlmReply.Stop.END;
            JsonNode usage = response.path("usage");
            return new LlmReply(text.toString(), stop == LlmReply.Stop.TOOLS ? calls : List.of(), stop,
                    usage.path("input_tokens").asLong(), usage.path("output_tokens").asLong());
        }

        private LlmException failed(JsonNode error) {
            return new LlmException(LlmProvider.OPENAI.label() + ": " + error.path("message").asText("응답을 만들지 못했습니다."));
        }

        @Override
        public void close() {
        }
    }
}
