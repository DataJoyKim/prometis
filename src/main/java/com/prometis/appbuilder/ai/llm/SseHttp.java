package com.prometis.appbuilder.ai.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * OpenAI 형식 API 를 부르는 작은 도우미 (JSON 요청, SSE 응답).
 */
class SseHttp {
    private static final Set<Integer> RETRYABLE = Set.of(429, 500, 502, 503, 529);
    private static final int MAX_ATTEMPTS = 3;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final LlmProvider provider;
    private final String baseUrl;
    private final ObjectMapper objectMapper;

    SseHttp(LlmProvider provider, String baseUrl, ObjectMapper objectMapper) {
        this.provider = provider;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.objectMapper = objectMapper;
    }

    List<String> models(String apiKey, Predicate<String> filter) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/models"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + headerValue(apiKey))
                .GET().build();
        try (InputStream body = send(request)) {
            List<String> models = new ArrayList<>();
            for(JsonNode model : objectMapper.readTree(body).path("data")) {
                String id = model.path("id").asText("").replaceFirst("^models/", "");
                if(filter.test(id)) {
                    models.add(id);
                }
            }
            models.sort(java.util.Comparator.reverseOrder());
            return models;
        }
        catch (IOException e) {
            throw disconnected(e);
        }
    }

    /** data: 줄의 JSON 을 하나씩 넘긴다. 응답이 끝나면 돌아온다 */
    void stream(String path, String apiKey, JsonNode payload, Consumer<JsonNode> onEvent) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                // 응답 헤더를 받을 때까지의 제한. 받은 뒤의 전체 시간은 AiChatRunner 가 끊는다
                .timeout(Duration.ofMinutes(5))
                .header("Authorization", "Bearer " + headerValue(apiKey))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8)).build();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(send(request), StandardCharsets.UTF_8))) {
            StringBuilder data = new StringBuilder();
            String line;
            while((line = reader.readLine()) != null) {
                if(line.startsWith("data:")) {
                    data.append(data.isEmpty() ? "" : "\n").append(line.substring(5).stripLeading());
                }
                else if(line.isEmpty()) {
                    emit(data, onEvent);
                }
            }
            emit(data, onEvent);
        }
        catch (IOException e) {
            throw disconnected(e);
        }
    }

    private void emit(StringBuilder data, Consumer<JsonNode> onEvent) throws JsonProcessingException {
        String text = data.toString();
        data.setLength(0);
        if(!text.isBlank() && !text.equals("[DONE]")) {
            onEvent.accept(objectMapper.readTree(text));
        }
    }

    // 아직 응답 본문을 읽기 전이므로 일시적인 실패는 다시 보내도 된다
    private InputStream send(HttpRequest request) throws IOException {
        try {
            for(int attempt = 1; ; attempt++) {
                HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if(response.statusCode() / 100 == 2) {
                    return response.body();
                }
                String body;
                try (InputStream stream = response.body()) {
                    body = new String(stream.readNBytes(20_000), StandardCharsets.UTF_8);
                }
                if(attempt >= MAX_ATTEMPTS || !RETRYABLE.contains(response.statusCode())) {
                    throw LlmException.ofStatus(provider, response.statusCode(), errorMessage(body), null);
                }
                Thread.sleep(1000L * attempt * attempt);
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("중단되었습니다.", e);
        }
    }

    private String errorMessage(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            // Gemini 는 오류를 배열로 감싸 보내기도 한다
            JsonNode error = (root.isArray() ? root.path(0) : root).path("error");
            return error.isTextual() ? error.asText() : error.path("message").asText(null);
        }
        catch (JsonProcessingException e) {
            return null;
        }
    }

    private LlmException disconnected(IOException e) {
        return new LlmException(provider.label() + ": 연결하지 못했거나 응답이 끊겼습니다. 잠시 뒤에 다시 시도해주세요.", e);
    }

    // 줄바꿈 같은 글자가 든 키는 헤더에 넣을 수 없다
    private String headerValue(String apiKey) {
        if(!apiKey.matches("[\\x21-\\x7E]+")) {
            throw LlmException.ofStatus(provider, 401, null, null);
        }
        return apiKey;
    }

    JsonNode readArguments(String json) {
        try {
            JsonNode node = objectMapper.readTree(json == null || json.isBlank() ? "{}" : json);
            return node != null && node.isObject() ? node : null;
        }
        catch (JsonProcessingException e) {
            return null;
        }
    }
}
