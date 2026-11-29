package com.prometis.appbuilder.app.executor.script;

import com.prometis.appbuilder.app.node.NodeConfig;
import com.prometis.appbuilder.app.node.executor.CodeExecutor;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * platform.script.timeout: 시간을 넘긴 스크립트는 중단되고, 그 뒤의 실행에는 영향이 없다.
 */
class ScriptEngineTimeoutTest {

    @Test
    void 시간을_넘긴_무한반복은_중단되고_시간제한_예외가_난다() {
        ScriptEngine engine = new ScriptEngine(new ScriptProperties(Duration.ofMillis(300)));

        long started = System.nanoTime();
        ScriptEngineTimeoutException e = assertThrows(ScriptEngineTimeoutException.class,
                () -> engine.execute("while (true) {}", List.of()));
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

        assertTrue(elapsedMillis < 5000, "중단까지 " + elapsedMillis + "ms");
        assertTrue(e.getMessage().contains("300ms"), e.getMessage());

        // 같은 엔진으로 다음 스크립트는 정상 실행된다 (앞의 타이머가 남아 끼어들지 않는다)
        assertDoesNotThrow(() -> assertEquals(2, ((Number) engine.execute("return params.length;", List.of(Map.of(), Map.of()))).intValue()));
    }

    @Test
    void 엔진_초기화는_시간_제한에_넣지_않는다() throws Exception {
        // 서버를 띄운 뒤 첫 실행은 JS 초기화에 몇 초가 걸린다. 그 시간이 제한에 들어가면 짧은 스크립트도 시간 초과로 실패한다
        ScriptEngine engine = new ScriptEngine(new ScriptProperties(Duration.ofMillis(300)));

        assertEquals(3, ((Number) engine.execute("return 1 + 2;", List.of())).intValue());
    }

    @Test
    void 시간_안에_끝나는_스크립트는_그대로_결과를_준다() throws Exception {
        ScriptEngine engine = new ScriptEngine(new ScriptProperties(Duration.ofSeconds(5)));

        assertEquals(499500, ((Number) engine.execute("var s = 0; for (var i = 0; i < 1000; i++) s += i; return s;", List.of())).intValue());
    }

    @Test
    void 영_이하면_제한하지_않고_비우면_기본값이다() {
        assertFalse(new ScriptProperties(Duration.ZERO).hasTimeout());
        assertEquals(ScriptProperties.DEFAULT_TIMEOUT, ScriptProperties.defaults().timeout());
        assertTrue(ScriptProperties.defaults().hasTimeout());
    }

    @Test
    void 코드_노드_테스트_실행은_시간제한_메시지를_에러로_준다() {
        CodeExecutor codeExecutor = new CodeExecutor(new ScriptEngine(new ScriptProperties(Duration.ofMillis(300))), new NodeConfig(), org.mockito.Mockito.mock(com.prometis.appbuilder.app.code.CodeFunctionRepository.class));

        CodeExecutor.CodeRunResult run = codeExecutor.run("for (;;) {}", List.of());

        assertFalse(run.success());
        assertTrue(run.error().contains("시간 제한"), run.error());
    }
}
