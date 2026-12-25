package com.prometis.appbuilder.mcp.simulate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.node.NodeExecutor;
import com.prometis.appbuilder.app.node.NodeInput;
import com.prometis.appbuilder.app.node.NodeResult;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.mcp.tool.McpToolException;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;

import java.util.*;

/**
 * 시뮬레이션에서 바깥에 영향을 주는 노드(SQL, 엔티티, REST 호출, 알림, 파일, 플러그인)를 대신한다. 실제로는 아무것도 부르지 않는다.
 *
 * mocks 의 키는 "{FunctionType}:{functionName}" 이고 값은
 *  - 객체 배열: 부를 때마다 이 행들을 돌려준다
 *  - 배열의 배열: n 번째 호출에 n 번째 행들을 돌려준다 (모자라면 마지막 것을 되풀이)
 *  - {"failure": "메시지"}: 노드를 실패로 끝낸다
 * mock 이 없으면 빈 결과로 성공하고 호출을 unmockedCalls 에 남긴다.
 */
public class MockNodeExecutor implements NodeExecutor {
    static final Set<FunctionType> MOCKED = EnumSet.of(FunctionType.SQL, FunctionType.ENTITY, FunctionType.REST_CLIENT,
            FunctionType.NOTIFICATION, FunctionType.FILE, FunctionType.PLUGIN);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final FunctionType functionType;
    private final Map<String, JsonNode> mocks;
    private final Map<String, Integer> callCounts;
    private final List<UnmockedCall> unmockedCalls;

    public record UnmockedCall(String key, Object params) {
    }

    MockNodeExecutor(FunctionType functionType, Map<String, JsonNode> mocks, Map<String, Integer> callCounts, List<UnmockedCall> unmockedCalls) {
        this.functionType = functionType;
        this.mocks = mocks;
        this.callCounts = callCounts;
        this.unmockedCalls = unmockedCalls;
    }

    /** mocks 인자를 읽고 형식을 검사한다 */
    static Map<String, JsonNode> readMocks(JsonNode node) {
        Map<String, JsonNode> mocks = new LinkedHashMap<>();
        if(node == null || node.isMissingNode() || node.isNull()) {
            return mocks;
        }
        if(!node.isObject()) {
            throw new McpToolException("mocks 는 {\"SQL:EMP_LIST\": [행...]} 형식의 객체여야 합니다.");
        }
        node.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            int colon = key.indexOf(':');
            FunctionType type = null;
            if(colon > 0) {
                try {
                    type = FunctionType.valueOf(key.substring(0, colon));
                }
                catch (IllegalArgumentException ignored) {
                    // 아래에서 알린다
                }
            }
            if(type == null || !MOCKED.contains(type) || colon == key.length() - 1) {
                throw new McpToolException("mocks 키 '" + key + "' 가 올바르지 않습니다. {FunctionType}:{functionName} 형식이고 FunctionType 은 " + MOCKED + " 중 하나입니다.");
            }
            JsonNode value = entry.getValue();
            boolean rows = value.isArray() && allOf(value, JsonNode::isObject);
            boolean calls = value.isArray() && value.size() > 0 && allOf(value, call -> call.isArray() && allOf(call, JsonNode::isObject));
            boolean failure = value.isObject() && value.path("failure").isTextual();
            if(!rows && !calls && !failure) {
                throw new McpToolException("mocks '" + key + "' 의 값은 객체 배열, 호출별 객체 배열의 배열, {\"failure\": \"메시지\"} 중 하나여야 합니다.");
            }
            mocks.put(key, value);
        });
        return mocks;
    }

    private static boolean allOf(JsonNode array, java.util.function.Predicate<JsonNode> test) {
        for(JsonNode item : array) {
            if(!test.test(item)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, List<Map<String, Object>> params) {
        return respond(functionName, params);
    }

    @Override
    public NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, NodeInput input) {
        return respond(functionName, input.isAllMessages() ? input.messages() : input.rows());
    }

    private NodeResult respond(String functionName, Object params) {
        String key = functionType.name() + ":" + functionName;
        int call = callCounts.merge(key, 1, Integer::sum);
        JsonNode mock = mocks.get(key);

        if(mock == null) {
            unmockedCalls.add(new UnmockedCall(key, params));
            return NodeResult.builder().resultType(ResultType.SUCCESS).results(new ArrayList<>()).build();
        }
        if(mock.isObject()) {
            return NodeResult.builder().resultType(ResultType.FAILURE).results(new ArrayList<>())
                    .message(mock.path("failure").asText()).build();
        }

        JsonNode rows = mock;
        if(mock.size() > 0 && mock.get(0).isArray()) {
            rows = mock.get(Math.min(call, mock.size()) - 1);
        }
        List<Map<String, Object>> results = new ArrayList<>();
        for(JsonNode row : rows) {
            results.add(MAPPER.convertValue(row, LinkedHashMap.class));
        }
        return NodeResult.builder().resultType(ResultType.SUCCESS).results(results).build();
    }
}
