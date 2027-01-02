package com.prometis.appbuilder.ai.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.helpers.BetaMessageAccumulator;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.ai.AiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Claude (공식 Java SDK, Messages API 스트리밍).
 */
@Component
@RequiredArgsConstructor
public class AnthropicLlmClient implements LlmClient {
    // effort 를 받는 모델 (Claude 5 계열). 그 전 모델은 일부가 거절하므로 보내지 않는다
    private static final Pattern EFFORT_MODEL = Pattern.compile("claude-(opus|sonnet|haiku|fable|mythos)-5(-.*)?");
    // 거절되면 서버가 다른 모델로 이어서 답하는 기능을 쓸 수 있는 모델
    private static final Set<String> FALLBACK_MODELS = Set.of("claude-opus-5-6", "claude-opus-5-5", "claude-opus-5",
            "claude-sonnet-5-6", "claude-sonnet-5-5", "claude-fable-5-2", "claude-fable-5-1");

    private final AiProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public LlmProvider provider() {
        return LlmProvider.ANTHROPIC;
    }

    @Override
    public List<String> listModels(String apiKey) {
        AnthropicClient client = client(apiKey, Duration.ofSeconds(20));
        try {
            List<String> models = new ArrayList<>();
            client.models().list().autoPager().forEach(model -> models.add(model.id()));
            return models;
        }
        catch (AnthropicException e) {
            throw translate(e);
        }
        finally {
            client.close();
        }
    }

    @Override
    public LlmSession open(LlmRequest request) {
        return new Session(client(request.apiKey(), Duration.ofMinutes(10)), request);
    }

    private AnthropicClient client(String apiKey, Duration timeout) {
        return AnthropicOkHttpClient.builder().apiKey(apiKey).baseUrl(properties.anthropicBaseUrl()).timeout(timeout).build();
    }

    private static LlmException translate(AnthropicException e) {
        if(e instanceof AnthropicServiceException service) {
            return LlmException.ofStatus(LlmProvider.ANTHROPIC, service.statusCode(), service.apiMessage().orElse(null), e);
        }
        return new LlmException(LlmProvider.ANTHROPIC.label() + ": 연결하지 못했거나 응답이 끊겼습니다. 잠시 뒤에 다시 시도해주세요.", e);
    }

    private class Session implements LlmSession {
        private final AnthropicClient client;
        private final MessageCreateParams.Builder params;

        Session(AnthropicClient client, LlmRequest request) {
            this.client = client;
            this.params = MessageCreateParams.builder()
                    .model(request.model())
                    .maxTokens(properties.maxOutputTokens())
                    // 지침과 도구는 늘 같으므로 질문이 달라도 캐시를 쓰고, 아래 cacheControl 은 도구를 오가는 동안 늘어나는 내역을 캐시한다
                    .systemOfBetaTextBlockParams(List.of(BetaTextBlockParam.builder()
                            .text(request.system())
                            .cacheControl(BetaCacheControlEphemeral.builder().build())
                            .build()))
                    .cacheControl(BetaCacheControlEphemeral.builder().build());
            if(EFFORT_MODEL.matcher(request.model()).matches()) {
                params.outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(properties.claudeEffort())).build());
            }
            if(FALLBACK_MODELS.contains(request.model())) {
                params.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
            }
            request.tools().forEach(tool -> params.addTool(toolOf(tool)));
            for(LlmRequest.Turn turn : request.history()) {
                if(turn.user()) {
                    params.addUserMessage(turn.text());
                }
                else {
                    params.addAssistantMessage(turn.text());
                }
            }
        }

        @SuppressWarnings("unchecked")
        private BetaTool toolOf(LlmTool tool) {
            Map<String, JsonValue> props = new LinkedHashMap<>();
            ((Map<String, Object>) tool.inputSchema().getOrDefault("properties", Map.of()))
                    .forEach((name, schema) -> props.put(name, JsonValue.from(schema)));
            return BetaTool.builder()
                    .name(tool.name())
                    .description(tool.description())
                    .inputSchema(BetaTool.InputSchema.builder()
                            .properties(BetaTool.InputSchema.Properties.builder().putAllAdditionalProperties(props).build())
                            .required((List<String>) tool.inputSchema().getOrDefault("required", List.of()))
                            .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                            .build())
                    // 큰 파일을 쓰는 동안에도 스트림이 끊기지 않게 한다. 인자는 도구를 실행하기 전에 AiToolbox 가 검사한다
                    .eagerInputStreaming(true)
                    .build();
        }

        @Override
        public LlmReply sendUser(String text, Consumer<String> onText) {
            params.addUserMessage(text);
            return send(onText);
        }

        @Override
        public LlmReply sendToolResults(List<LlmToolResult> results, Consumer<String> onText) {
            params.addUserMessageOfContentBlockParams(results.stream()
                    .map(result -> BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
                            .toolUseId(result.callId())
                            .content(result.content())
                            .isError(result.error())
                            .build()))
                    .toList());
            return send(onText);
        }

        private LlmReply send(Consumer<String> onText) {
            BetaMessageAccumulator accumulator = BetaMessageAccumulator.create();
            BetaMessage message;
            try (StreamResponse<BetaRawMessageStreamEvent> stream = client.beta().messages().createStreaming(params.build())) {
                stream.stream()
                        .peek(accumulator::accumulate)
                        .flatMap(event -> event.contentBlockDelta().stream())
                        .flatMap(event -> event.delta().text().stream())
                        .forEach(delta -> onText.accept(delta.text()));
                message = accumulator.message();
            }
            catch (AnthropicException e) {
                throw translate(e);
            }
            // 추론 블록까지 받은 그대로 내역에 붙인다
            params.addMessage(message);

            StringBuilder text = new StringBuilder();
            List<LlmToolCall> calls = new ArrayList<>();
            for(BetaContentBlock block : message.content()) {
                block.text().ifPresent(part -> text.append(part.text()));
                block.toolUse().ifPresent(use -> calls.add(new LlmToolCall(use.id(), use.name(), argumentsOf(use))));
            }

            BetaStopReason reason = message.stopReason().orElse(BetaStopReason.END_TURN);
            LlmReply.Stop stop;
            if(reason.equals(BetaStopReason.TOOL_USE)) stop = LlmReply.Stop.TOOLS;
            else if(reason.equals(BetaStopReason.REFUSAL)) stop = LlmReply.Stop.REFUSED;
            else if(reason.equals(BetaStopReason.END_TURN) || reason.equals(BetaStopReason.STOP_SEQUENCE)) stop = LlmReply.Stop.END;
            else stop = LlmReply.Stop.LENGTH;

            BetaUsage usage = message.usage();
            long input = usage.inputTokens() + usage.cacheCreationInputTokens().orElse(0L) + usage.cacheReadInputTokens().orElse(0L);
            return new LlmReply(text.toString(), stop == LlmReply.Stop.TOOLS ? calls : List.of(), stop, input, usage.outputTokens());
        }

        private JsonNode argumentsOf(BetaToolUseBlock use) {
            try {
                JsonNode node = objectMapper.valueToTree(use._input().convert(Map.class));
                return node != null && node.isObject() ? node : null;
            }
            catch (RuntimeException e) {
                return null;
            }
        }

        @Override
        public void close() {
            client.close();
        }
    }
}
