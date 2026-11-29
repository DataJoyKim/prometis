package com.prometis.appbuilder.app.workflow;

import java.util.*;

/**
 * 반복(LOOP) 노드의 반복 흐름은 반복 노드 안에서만 이어진다.
 *
 * 반복 흐름 = 반복 노드의 반복(EACH) 연결선이 가리키는 노드부터 나가는 연결선을 따라간 노드들 (반복 노드 자신은 빼고).
 * 반복 흐름의 노드로 들어오는 연결선은 반복 흐름 안의 노드에서 오거나, 반복 노드의 반복(EACH) 연결선이어야 한다.
 * 그래서 반복 흐름의 노드를 완료 쪽 노드로 잇거나(그 노드가 반복 흐름에 들어가 완료 쪽 연결선이 규칙을 어긴다),
 * 밖의 노드에서 반복 흐름 안으로 들어올 수 없다. 반복 흐름에서 반복 노드로 되돌아가는 연결선("다음 행으로")은 된다.
 *
 * 빌더 화면(workflow-builder.html 의 loopRuleViolation)과 같은 규칙이다.
 */
public final class LoopFlowRule {
    public static final String LOOP = "LOOP";
    public static final String EACH = "EACH";

    public record Edge(String sourceNodeId, String targetNodeId, String branchType) {
    }

    private LoopFlowRule() {
    }

    /**
     * @param nodeTypes nodeId -> functionType 이름
     * @return 규칙을 어긴 첫 연결선의 설명. 없으면 null
     */
    public static String violation(Map<String, String> nodeTypes, List<Edge> edges) {
        Map<String, List<Edge>> outgoing = new HashMap<>();
        for(Edge edge : edges) {
            outgoing.computeIfAbsent(edge.sourceNodeId(), key -> new ArrayList<>()).add(edge);
        }

        for(Map.Entry<String, String> entry : nodeTypes.entrySet()) {
            if(!LOOP.equals(entry.getValue())) {
                continue;
            }
            String loopId = entry.getKey();
            Set<String> body = bodyOf(loopId, outgoing);

            for(Edge edge : edges) {
                if(!body.contains(edge.targetNodeId())) {
                    continue;
                }
                boolean fromBody = body.contains(edge.sourceNodeId());
                boolean fromLoopEach = loopId.equals(edge.sourceNodeId()) && EACH.equals(edge.branchType());
                if(!fromBody && !fromLoopEach) {
                    return "반복 흐름 안의 노드 [" + edge.targetNodeId() + "] 로는 반복 흐름 밖의 노드 [" + edge.sourceNodeId()
                            + "] 에서 연결할 수 없습니다. 반복 흐름의 노드는 반복 노드 [" + loopId + "] 안에서만 연결할 수 있습니다.";
                }
            }
        }
        return null;
    }

    static Set<String> bodyOf(String loopId, Map<String, List<Edge>> outgoing) {
        Set<String> body = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        for(Edge edge : outgoing.getOrDefault(loopId, List.of())) {
            if(EACH.equals(edge.branchType())) {
                queue.add(edge.targetNodeId());
            }
        }
        while(!queue.isEmpty()) {
            String nodeId = queue.poll();
            if(nodeId == null || nodeId.equals(loopId) || !body.add(nodeId)) {
                continue;
            }
            for(Edge edge : outgoing.getOrDefault(nodeId, List.of())) {
                queue.add(edge.targetNodeId());
            }
        }
        return body;
    }
}
