package com.prometis.appbuilder.app.workflow.log;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.prometis.appbuilder.app.node.WorkflowNode;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 워크플로우 실행 한 번 동안 노드 실행 기록을 메모리에 모은다. 실행이 끝나면 WorkflowExecutionLogService 가 실행 로그와 함께 한 번에 저장한다.
 * 요청/응답은 노드가 시작/끝나는 그 순간에 JSON 으로 바꿔 둔다 (메시지 저장소의 행은 뒤의 노드가 고칠 수 있다).
 * 실행은 한 스레드에서 차례로 돌기 때문에 동기화하지 않는다.
 */
public class NodeExecutionTrace {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .findAndRegisterModules()
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final String executionId;
    private final int maxDataLength;
    private final int maxNodes;
    private final List<Entry> entries = new ArrayList<>();
    // 지금 돌고 있는 반복의 행 번호 (바깥 반복부터)
    private final Deque<Integer> loopRows = new ArrayDeque<>();
    private int seq = 0;
    private int dropped = 0;

    public NodeExecutionTrace(String executionId, int maxDataLength, int maxNodes) {
        this.executionId = executionId;
        this.maxDataLength = maxDataLength;
        this.maxNodes = maxNodes;
    }

    /**
     * 노드 실행을 시작한다. trace 가 없으면(노드 로그를 끈 경우) 아무것도 하지 않는 Entry 를 준다.
     *
     * @param request 노드로 들어온 요청 파라미터 (행 배열, 또는 모든메시지면 저장소 전체)
     */
    public static Entry begin(NodeExecutionTrace trace, String workflowCode, int depth, WorkflowNode node, Object request) {
        return trace == null ? Entry.NOOP : trace.begin(workflowCode, depth, node, request);
    }

    private Entry begin(String workflowCode, int depth, WorkflowNode node, Object request) {
        seq++;
        if(entries.size() >= maxNodes) {
            dropped++;
            return Entry.NOOP;
        }

        Entry entry = new Entry(this);
        entry.seq = seq;
        entry.workflowCode = workflowCode;
        entry.depth = depth;
        entry.loopPath = loopRows.isEmpty() ? null : loopRows.stream().map(String::valueOf).collect(Collectors.joining("/"));
        entry.nodeId = node.getNodeId();
        entry.functionType = node.getFunctionType() == null ? null : node.getFunctionType().name();
        entry.functionName = node.getFunctionName();
        entry.startedAt = LocalDateTime.now();
        entry.startedNanos = System.nanoTime();
        Json json = toJson(request);
        entry.requestData = json.text;
        entry.requestTruncated = json.truncated;
        entries.add(entry);
        return entry;
    }

    public static void enterLoopRow(NodeExecutionTrace trace, int row) {
        if(trace != null) {
            trace.loopRows.addLast(row);
        }
    }

    public static void exitLoopRow(NodeExecutionTrace trace) {
        if(trace != null && !trace.loopRows.isEmpty()) {
            trace.loopRows.removeLast();
        }
    }

    public String getExecutionId() {
        return executionId;
    }

    public List<Entry> getEntries() {
        return entries;
    }

    // maxNodesPerExecution 을 넘어 남기지 못한 노드 수
    public int getDropped() {
        return dropped;
    }

    private Json toJson(Object value) {
        String text;
        try {
            text = MAPPER.writeValueAsString(value);
        }
        catch (Exception e) {
            text = "\"(JSON 으로 바꿀 수 없는 값: " + e.getClass().getSimpleName() + ")\"";
        }
        if(text.length() > maxDataLength) {
            return new Json(text.substring(0, maxDataLength), true);
        }
        return new Json(text, false);
    }

    private record Json(String text, boolean truncated) {
    }

    public static class Entry {
        static final Entry NOOP = new Entry(null);

        private final NodeExecutionTrace trace;
        int seq;
        String workflowCode;
        int depth;
        String loopPath;
        String nodeId;
        String functionType;
        String functionName;
        LocalDateTime startedAt;
        long startedNanos;
        String requestData;
        boolean requestTruncated;
        NodeExecutionResult resultType;
        String errorMessage;
        String responseData;
        boolean responseTruncated;
        Long durationMs;

        private Entry(NodeExecutionTrace trace) {
            this.trace = trace;
        }

        public void success(Object response) {
            finish(NodeExecutionResult.SUCCESS, null, response);
        }

        public void failure(String message, Object response) {
            finish(NodeExecutionResult.FAILURE, message, response);
        }

        public void failure(Throwable e) {
            if(isFinished()) {
                return;
            }
            String message = e.getMessage();
            finish(NodeExecutionResult.FAILURE, e.getClass().getSimpleName() + (message == null ? "" : ": " + message), null);
        }

        public void stopped(String message, Object response) {
            finish(NodeExecutionResult.STOPPED, message, response);
        }

        private boolean isFinished() {
            return trace == null || resultType != null;
        }

        private void finish(NodeExecutionResult result, String message, Object response) {
            if(isFinished()) {
                return;
            }
            resultType = result;
            errorMessage = message;
            durationMs = (System.nanoTime() - startedNanos) / 1_000_000;
            if(response != null) {
                Json json = trace.toJson(response);
                responseData = json.text;
                responseTruncated = json.truncated;
            }
        }

        public int getSeq() {
            return seq;
        }

        public NodeExecutionResult getResultType() {
            return resultType;
        }

        public String getErrorMessage() {
            return errorMessage;
        }

        public String getRequestData() {
            return requestData;
        }

        public String getResponseData() {
            return responseData;
        }

        public String getFunctionType() {
            return functionType;
        }

        public String getFunctionName() {
            return functionName;
        }

        public String getNodeId() {
            return nodeId;
        }

        public String getLoopPath() {
            return loopPath;
        }

        public String getWorkflowCode() {
            return workflowCode;
        }

        public int getDepth() {
            return depth;
        }

        WorkflowNodeExecutionLog toLog(String applicationId, Long userId, String userName) {
            return WorkflowNodeExecutionLog.builder()
                    .applicationId(applicationId)
                    .executionId(trace.executionId)
                    .seq(seq)
                    .workflowCode(workflowCode)
                    .depth(depth)
                    .loopPath(loopPath)
                    .nodeId(nodeId)
                    .functionType(functionType)
                    .functionName(functionName)
                    .userId(userId)
                    .userName(userName)
                    // 끝나지 않은 채 남은 노드는 없어야 하지만, 혹시 있으면 실패로 본다
                    .resultType(resultType == null ? NodeExecutionResult.FAILURE : resultType)
                    .errorMessage(truncate(resultType == null ? "노드 실행이 끝나지 않았습니다." : errorMessage))
                    .requestData(requestData)
                    .requestTruncated(requestTruncated)
                    .responseData(responseData)
                    .responseTruncated(responseTruncated)
                    .startedAt(startedAt)
                    .durationMs(durationMs)
                    .executedDate(startedAt.toLocalDate())
                    .build();
        }

        private static String truncate(String value) {
            int max = WorkflowNodeExecutionLog.ERROR_MESSAGE_MAX_LENGTH;
            return value == null || value.length() <= max ? value : value.substring(0, max);
        }
    }
}
