package com.prometis.appbuilder.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.ai.AiProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 업체별 통신: 도구 호출을 읽고, 결과를 보낼 때 업체가 준 내역(추론, 서명)을 그대로 돌려주는지 가짜 서버로 본다.
 */
class LlmClientTest {
    private final SseServer server = new SseServer();
    private final ObjectMapper mapper = new ObjectMapper();
    private final AiProperties properties = new AiProperties(null, null, null, null, null, null, null, server.url(), server.url(), server.url(), null, null, null, null, null);
    private final StringBuilder streamed = new StringBuilder();

    @AfterEach
    void close() {
        server.close();
    }

    private static LlmRequest request(String model) {
        return new LlmRequest("test-key", model, "지침", List.of(new LlmRequest.Turn(true, "앞 질문"), new LlmRequest.Turn(false, "앞 답")),
                List.of(new LlmTool("read", "읽기", Map.of("type", "object",
                        "properties", Map.of("path", Map.of("type", "string")), "required", List.of("path")))));
    }

    private LlmReply roundTrip(LlmClient client, String model) {
        try (LlmSession session = client.open(request(model))) {
            LlmReply first = session.sendUser("질문", streamed::append);
            assertEquals(LlmReply.Stop.TOOLS, first.stop());
            assertEquals(1, first.toolCalls().size());
            assertEquals("call1", first.toolCalls().get(0).id());
            assertEquals("read", first.toolCalls().get(0).name());
            assertEquals("a.json", first.toolCalls().get(0).arguments().path("path").asText());
            return session.sendToolResults(List.of(new LlmToolResult("call1", "내용", false)), streamed::append);
        }
    }

    @Test
    void claude_는_추론_블록까지_그대로_다시_보낸다() {
        String start = "{\"type\":\"message_start\",\"message\":{\"id\":\"m\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-opus-5-6\",\"content\":[],\"stop_reason\":null,\"stop_sequence\":null,\"usage\":{\"input_tokens\":10,\"output_tokens\":1}}}";
        server.responses.add(body -> SseServer.sse(start,
                "{\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"thinking\",\"thinking\":\"\",\"signature\":\"\"}}",
                "{\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"signature_delta\",\"signature\":\"SIG\"}}",
                "{\"type\":\"content_block_stop\",\"index\":0}",
                "{\"type\":\"content_block_start\",\"index\":1,\"content_block\":{\"type\":\"tool_use\",\"id\":\"call1\",\"name\":\"read\",\"input\":{}}}",
                "{\"type\":\"content_block_delta\",\"index\":1,\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"path\\\":\"}}",
                "{\"type\":\"content_block_delta\",\"index\":1,\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"\\\"a.json\\\"}\"}}",
                "{\"type\":\"content_block_stop\",\"index\":1}",
                "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"tool_use\",\"stop_sequence\":null},\"usage\":{\"output_tokens\":7}}",
                "{\"type\":\"message_stop\"}"));
        server.responses.add(body -> SseServer.sse(start,
                "{\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"text\",\"text\":\"\"}}",
                "{\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"끝\"}}",
                "{\"type\":\"content_block_stop\",\"index\":0}",
                "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\",\"stop_sequence\":null},\"usage\":{\"output_tokens\":2}}",
                "{\"type\":\"message_stop\"}"));

        LlmReply last = roundTrip(new AnthropicLlmClient(properties, mapper), "claude-opus-5-6");

        assertEquals(LlmReply.Stop.END, last.stop());
        assertEquals("끝", last.text());
        assertEquals("끝", streamed.toString());
        assertEquals(2, last.outputTokens());
        JsonNode second = server.requests.get(1);
        assertEquals("medium", second.path("output_config").path("effort").asText());
        assertEquals("default", second.path("fallbacks").asText());
        assertFalse(second.has("thinking"));
        assertEquals("string", second.path("tools").path(0).path("input_schema").path("properties").path("path").path("type").asText());
        JsonNode messages = second.path("messages");
        assertEquals(5, messages.size());
        assertEquals("SIG", messages.path(3).path("content").path(0).path("signature").asText());
        assertEquals("a.json", messages.path(3).path("content").path(1).path("input").path("path").asText());
        assertEquals("call1", messages.path(4).path("content").path(0).path("tool_use_id").asText());
        // 앞 요청의 내역은 그대로 있어야 한다 (뒤에 붙이기만 한다)
        for(int i = 0; i < server.requests.get(0).path("messages").size(); i++) {
            assertEquals(server.requests.get(0).path("messages").path(i), messages.path(i));
        }
        assertEquals("Bearer test-key", server.authorizations.get(0));
    }

    @Test
    void openai_는_출력_항목을_모두_다시_보낸다() {
        server.responses.add(body -> SseServer.sse("{\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":["
                + "{\"type\":\"reasoning\",\"id\":\"r1\",\"encrypted_content\":\"ENC\"},"
                + "{\"type\":\"function_call\",\"call_id\":\"call1\",\"name\":\"read\",\"arguments\":\"{\\\"path\\\":\\\"a.json\\\"}\"}],"
                + "\"usage\":{\"input_tokens\":3,\"output_tokens\":4}}}"));
        server.responses.add(body -> SseServer.sse("{\"type\":\"response.output_text.delta\",\"delta\":\"끝\"}",
                "{\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"output_text\",\"text\":\"끝\"}]}]}}"));

        LlmReply last = roundTrip(new OpenAiLlmClient(properties, mapper), "gpt-x");

        assertEquals("끝", last.text());
        assertEquals("끝", streamed.toString());
        JsonNode input = server.requests.get(1).path("input");
        assertFalse(server.requests.get(1).path("store").asBoolean(true));
        assertEquals("ENC", input.path(3).path("encrypted_content").asText());
        assertEquals("function_call", input.path(4).path("type").asText());
        assertEquals("call1", input.path(5).path("call_id").asText());
        assertEquals("내용", input.path(5).path("output").asText());
        assertEquals("Bearer test-key", server.authorizations.get(0));
    }

    @Test
    void gemini_는_나뉘어_온_도구_호출을_합치고_서명을_돌려준다() {
        server.responses.add(body -> SseServer.sse(
                "{\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call1\",\"type\":\"function\",\"extra_content\":{\"google\":{\"thought_signature\":\"SIG\"}},\"function\":{\"name\":\"read\",\"arguments\":\"{\\\"path\\\":\"}}]}}]}",
                "{\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"a.json\\\"}\"}}]},\"finish_reason\":\"stop\"}]}", "[DONE]"));
        server.responses.add(body -> SseServer.sse("{\"choices\":[{\"delta\":{\"content\":\"끝\"},\"finish_reason\":\"stop\"}]}",
                "{\"choices\":[],\"usage\":{\"prompt_tokens\":5,\"completion_tokens\":6}}", "[DONE]"));

        LlmReply last = roundTrip(new GeminiLlmClient(properties, mapper), "gemini-x");

        assertEquals("끝", last.text());
        assertEquals(6, last.outputTokens());
        JsonNode messages = server.requests.get(1).path("messages");
        JsonNode call = messages.path(4).path("tool_calls").path(0);
        assertEquals("SIG", call.path("extra_content").path("google").path("thought_signature").asText());
        assertEquals("{\"path\":\"a.json\"}", call.path("function").path("arguments").asText());
        assertFalse(call.has("index"));
        assertEquals("call1", messages.path(5).path("tool_call_id").asText());
    }

    @Test
    void 키가_틀리면_알아들을_수_있는_오류로_바꾼다() {
        for(LlmClient client : List.of(new AnthropicLlmClient(properties, mapper), new OpenAiLlmClient(properties, mapper), new GeminiLlmClient(properties, mapper))) {
            server.models = SseServer.json(401, "{\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid key\"}}");
            LlmException e = assertThrows(LlmException.class, () -> client.listModels("wrong"));
            assertTrue(e.getMessage().contains("API 키가 올바르지 않습니다"), e.getMessage());
            assertFalse(e.getMessage().contains("wrong"));
        }
    }

    @Test
    void 대화에_쓸_수_있는_모델만_보여준다() {
        server.models = SseServer.json(200, "{\"data\":[{\"id\":\"gpt-x\"},{\"id\":\"gpt-image-1\"},{\"id\":\"text-embedding-3\"},{\"id\":\"o9\"},{\"id\":\"models/gemini-x\"},{\"id\":\"models/gemini-x-tts\"}]}");
        assertEquals(List.of("o9", "gpt-x"), new OpenAiLlmClient(properties, mapper).listModels("k"));
        assertEquals(List.of("gemini-x"), new GeminiLlmClient(properties, mapper).listModels("k"));
    }
}
