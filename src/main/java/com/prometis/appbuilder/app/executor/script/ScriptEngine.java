package com.prometis.appbuilder.app.executor.script;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
@EnableConfigurationProperties(ScriptProperties.class)
public class ScriptEngine {
    // 실행 시간을 넘긴 스크립트의 Context 를 강제로 닫는 타이머. 데몬 스레드라 서버 종료를 막지 않는다
    private static final ScheduledExecutorService TIMEOUT_TIMER = Executors.newScheduledThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "script-timeout");
        thread.setDaemon(true);
        return thread;
    });

    // 모든 실행이 함께 쓰는 GraalVM 엔진. 언어 초기화와 파싱 결과를 실행마다 다시 하지 않게 한다.
    // (실행마다 엔진을 새로 만들면 서버를 띄운 뒤 첫 실행에서 JS 초기화에만 몇 초가 걸린다)
    private static final Engine SHARED_ENGINE = Engine.newBuilder()
            .option("engine.WarnInterpreterOnly", "false") // GraalVM 사용안함으로 false 처리
            .build();

    private final ScriptProperties properties;

    public ScriptEngine() {
        this(ScriptProperties.defaults());
    }

    @Autowired
    public ScriptEngine(ScriptProperties properties) {
        this.properties = properties == null ? ScriptProperties.defaults() : properties;
    }

    public Object execute(String script, List<Map<String, Object>> params) throws ScriptEngineExecuteException {
        return executeWith(script, params == null ? Collections.emptyList() : params);
    }

    /**
     * params 에 행 목록 대신 아무 JSON 값(예: 메시지 저장소 전체 {메시지ID: 행 목록})을 넘긴다.
     */
    public Object executeWith(String script, Object params) throws ScriptEngineExecuteException {
        try {
            ObjectMapper objectMapper = new ObjectMapper();
            String paramsJson = objectMapper.writeValueAsString(params == null ? Collections.emptyList() : params);

            String languageId = "js";

            try (Context context = Context.newBuilder(languageId)
                    .engine(SHARED_ENGINE)
                    .allowAllAccess(false).build()
            ) {
                // 요청메시지 Array 변환 (언어 초기화가 여기서 일어나므로 시간 제한에 넣지 않는다)
                context.getBindings(languageId)
                        .putMember("paramsJson", paramsJson);

                Value jsParams = context.eval(languageId, "JSON.parse(paramsJson)");

                context.getBindings(languageId)
                        .putMember("params", jsParams);

                // 함수로 감싸서 실행
                String wrappedScript = """
                        (function(params) {
                            %s
                        })(params)
                        """.formatted(script);

                // 시간 제한은 사용자 스크립트 실행부터 잰다. 넘기면 다른 스레드에서 Context 를 취소해, 실행 중인 eval 이 isCancelled 예외로 빠져나온다
                ScheduledFuture<?> timeout = properties.hasTimeout()
                        ? TIMEOUT_TIMER.schedule(() -> cancel(context), properties.timeout().toMillis(), TimeUnit.MILLISECONDS)
                        : null;
                try {
                    Value result = context.eval(languageId, wrappedScript);

                    return convertValue(result);
                }
                finally {
                    if(timeout != null) {
                        timeout.cancel(false);
                    }
                }
            }

        } catch(PolyglotException e) {
            if(e.isCancelled()) {
                throw new ScriptEngineTimeoutException(properties.timeout());
            }
            throw new ScriptEngineExecuteException(e.getMessage());
        } catch (Exception e) {
            throw new ScriptEngineExecuteException(e);
        }
    }

    private static void cancel(Context context) {
        try {
            context.close(true);
        }
        catch (Exception e) {
            log.debug("스크립트 Context 취소 중 예외", e);
        }
    }

    private Object convertValue(Value value) {
        if (value.isNull()) {
            return null;
        }

        if (value.isString()) {
            return value.asString();
        }

        if (value.isBoolean()) {
            return value.asBoolean();
        }

        if (value.isNumber()) {
            return value.as(Number.class);
        }

        if (value.hasArrayElements()) {
            List<Object> result = new ArrayList<>();

            for (long i = 0; i < value.getArraySize(); i++) {
                result.add(convertValue(value.getArrayElement(i)));
            }

            return result;
        }

        if (value.hasMembers()) {
            Map<String, Object> result = new LinkedHashMap<>();

            for (String key : value.getMemberKeys()) {
                result.put(key, convertValue(value.getMember(key)));
            }

            return result;
        }

        return value.as(Object.class);
    }
}
