package com.prometis.appbuilder.app.workflow;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LoopFlowRuleTest {
    private static final Map<String, String> TYPES = new LinkedHashMap<>();

    static {
        TYPES.put("n0", "SQL");
        TYPES.put("L1", "LOOP");
        TYPES.put("a", "SQL");
        TYPES.put("b", "SQL");
        TYPES.put("x", "SQL");
    }

    private static LoopFlowRule.Edge edge(String source, String target, String branchType) {
        return new LoopFlowRule.Edge(source, target, branchType);
    }

    @Test
    void 반복흐름_안에서만_잇고_반복노드로_되돌아가면_된다() {
        // n0 -> L1 -반복-> a -> b -> L1(다음 행),  L1 -완료-> x
        assertNull(LoopFlowRule.violation(TYPES, List.of(
                edge("n0", "L1", "DEFAULT"),
                edge("L1", "a", "EACH"),
                edge("a", "b", "DEFAULT"),
                edge("b", "L1", "DEFAULT"),
                edge("L1", "x", "DEFAULT"))));
    }

    @Test
    void 반복흐름의_노드를_완료쪽_노드로_이으면_안된다() {
        // b -> x 이면 x 가 반복 흐름에 들어가는데, x 로는 완료(L1 DEFAULT)에서도 들어온다
        assertNotNull(LoopFlowRule.violation(TYPES, List.of(
                edge("L1", "a", "EACH"),
                edge("a", "b", "DEFAULT"),
                edge("b", "x", "DEFAULT"),
                edge("L1", "x", "DEFAULT"))));
    }

    @Test
    void 밖의_노드에서_반복흐름_안으로_이으면_안된다() {
        assertNotNull(LoopFlowRule.violation(TYPES, List.of(
                edge("n0", "L1", "DEFAULT"),
                edge("L1", "a", "EACH"),
                edge("a", "b", "DEFAULT"),
                edge("n0", "b", "DEFAULT"))));
    }

    @Test
    void 반복노드의_완료로_반복흐름_노드를_가리켜도_안된다() {
        assertNotNull(LoopFlowRule.violation(TYPES, List.of(
                edge("L1", "a", "EACH"),
                edge("L1", "a", "DEFAULT"))));
    }
}
