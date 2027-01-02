package com.prometis.appbuilder.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/**
 * LLM 업체 흉내. 받은 요청을 모아 두고, 넣어 둔 응답을 차례로 돌려준다.
 */
public class SseServer implements AutoCloseable {
    public record Response(int status, String contentType, String body) {
    }

    public static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpServer server;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    public final List<JsonNode> requests = new CopyOnWriteArrayList<>();
    public final List<String> authorizations = new CopyOnWriteArrayList<>();
    public final Queue<Function<JsonNode, Response>> responses = new ConcurrentLinkedQueue<>();
    public volatile Response models = json(200, "{\"data\":[]}");

    public SseServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        }
        catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            authorizations.add(Objects.toString(exchange.getRequestHeaders().getFirst("Authorization"), exchange.getRequestHeaders().getFirst("X-Api-Key")));
            Response response;
            if("GET".equals(exchange.getRequestMethod())) {
                response = models;
            }
            else {
                JsonNode request = MAPPER.readTree(body);
                requests.add(request);
                Function<JsonNode, Response> next = responses.poll();
                response = next == null ? json(400, "{\"error\":{\"message\":\"no scripted response\"}}") : next.apply(request);
            }
            byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", response.contentType());
            try (exchange) {
                exchange.sendResponseHeaders(response.status(), bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            catch (IOException ignored) {
                // 중지 테스트: 받는 쪽이 먼저 끊었다
            }
        });
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public static Response json(int status, String body) {
        return new Response(status, "application/json", body);
    }

    public static Response sse(String... events) {
        StringBuilder body = new StringBuilder();
        for(String event : events) {
            JsonNode type;
            try {
                type = event.equals("[DONE]") ? null : MAPPER.readTree(event).get("type");
            }
            catch (IOException e) {
                throw new IllegalArgumentException(event, e);
            }
            if(type != null) {
                body.append("event: ").append(type.asText()).append("\n");
            }
            body.append("data: ").append(event).append("\n\n");
        }
        return new Response(200, "text/event-stream", body.toString());
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
