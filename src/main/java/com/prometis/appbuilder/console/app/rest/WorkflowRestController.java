package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.node.WorkflowNode;
import com.prometis.appbuilder.app.node.WorkflowNodeRepository;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.NodeMessagePolicy;
import com.prometis.appbuilder.app.workflow.access.HostMatcher;
import com.prometis.appbuilder.app.util.DataTypeUtil;
import com.prometis.appbuilder.app.workflow.LoopFlowRule;
import com.prometis.appbuilder.app.workflow.Workflow;
import com.prometis.appbuilder.app.workflow.WorkflowCallGraph;
import com.prometis.appbuilder.app.workflow.WorkflowPermission;
import com.prometis.appbuilder.app.workflow.WorkflowPermissionRepository;
import com.prometis.appbuilder.app.workflow.WorkflowCondition;
import com.prometis.appbuilder.app.workflow.WorkflowConditionRepository;
import com.prometis.appbuilder.app.workflow.WorkflowEdge;
import com.prometis.appbuilder.app.workflow.WorkflowEdgeRepository;
import com.prometis.appbuilder.app.workflow.WorkflowErrorResponse;
import com.prometis.appbuilder.app.workflow.WorkflowDomain;
import com.prometis.appbuilder.app.workflow.WorkflowDomainRepository;
import com.prometis.appbuilder.app.workflow.WorkflowErrorResponseRepository;
import com.prometis.appbuilder.app.workflow.WorkflowIpGroup;
import com.prometis.appbuilder.app.workflow.WorkflowIpGroupRepository;
import com.prometis.appbuilder.app.workflow.WorkflowMerge;
import com.prometis.appbuilder.app.workflow.WorkflowMergeRepository;
import com.prometis.appbuilder.app.workflow.merge.MergeSettings;
import com.prometis.appbuilder.app.workflow.WorkflowRepository;
import com.prometis.appbuilder.app.workflow.code.BranchType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController("console.WorkflowRestController")
@RequestMapping("/{applicationId}/console/api/workflow")
public class WorkflowRestController {
    @Autowired
    private WorkflowRepository repository;
    @Autowired
    private WorkflowNodeRepository workflowNodeRepository;
    @Autowired
    private WorkflowEdgeRepository workflowEdgeRepository;
    @Autowired
    private WorkflowConditionRepository workflowConditionRepository;
    @Autowired
    private WorkflowErrorResponseRepository workflowErrorResponseRepository;
    @Autowired
    private WorkflowPermissionRepository workflowPermissionRepository;
    @Autowired
    private WorkflowIpGroupRepository workflowIpGroupRepository;
    @Autowired
    private WorkflowDomainRepository workflowDomainRepository;
    @Autowired
    private WorkflowMergeRepository workflowMergeRepository;

    @Transactional
    @PostMapping("/save")
    public ResponseEntity<?> save(@PathVariable("applicationId") String applicationId, @RequestBody Map<String,Object> params) {
        Map<String,Object> workflowParams = (Map<String, Object>) params.get("workflow");
        List<Map<String,Object>> workflowNodeParams = (List<Map<String,Object>>) params.get("workflowNodes");
        List<Map<String,Object>> workflowEdgeParams = (List<Map<String,Object>>) params.get("workflowEdges");
        List<Map<String,Object>> workflowConditionParams = (List<Map<String,Object>>) params.get("workflowConditions");
        List<Map<String,Object>> workflowErrorResponseParams = (List<Map<String,Object>>) params.get("workflowErrorResponses");
        List<Map<String,Object>> workflowPermissionParams = (List<Map<String,Object>>) params.get("workflowPermission");
        List<Map<String,Object>> workflowIpGroupParams = (List<Map<String,Object>>) params.get("workflowIpGroup");
        List<Map<String,Object>> workflowDomainParams = (List<Map<String,Object>>) params.get("workflowDomain");
        List<Map<String,Object>> workflowMergeParams = (List<Map<String,Object>>) params.get("workflowMerges");

        // 저장 도중에 막으면 앞쪽 저장만 남으므로 도메인 형식은 저장을 시작하기 전에 본다.
        if(workflowDomainParams != null) {
            for(Map<String,Object> param : workflowDomainParams) {
                String domain = (String) param.get("domain");

                if(domain != null && !domain.isBlank() && !HostMatcher.isValidPattern(domain)) {
                    return new ResponseEntity<>(
                            Map.of("message", "도메인 형식이 올바르지않습니다. [" + domain + "]"),
                            HttpStatus.BAD_REQUEST
                    );
                }
            }
        }

        Long id = (workflowParams.get("id") == null || ((String) workflowParams.get("id")).isEmpty())
                ? null
                : Long.valueOf((String) workflowParams.get("id"));

        String displayName = (String) workflowParams.get("displayName");
        if(displayName == null || displayName.isBlank()) {
            return badRequest("워크플로우 이름을 입력하세요.");
        }

        // 기존 워크플로우는 저장된 코드를 쓴다 (코드는 생성 후 바뀌지 않는다).
        Workflow existing = null;
        String workflowCode;
        if(id == null) {
            workflowCode = (String) workflowParams.get("workflowCode");
            ResponseEntity<?> invalidCode = validateNewCode(applicationId, workflowCode);
            if(invalidCode != null) {
                return invalidCode;
            }
        }
        else {
            existing = repository.findById(id)
                    .filter(owned -> applicationId.equals(owned.getApplicationId()))
                    .orElseThrow();
            workflowCode = existing.getWorkflowCode();
        }

        // 노드별 IN/OUT 메시지 유형도 저장을 시작하기 전에 본다.
        ResponseEntity<?> invalidMessageType = validateMessageTypes(workflowNodeParams);
        if(invalidMessageType != null) {
            return invalidMessageType;
        }

        // 반복 흐름의 노드는 반복 노드 안에서만 연결할 수 있다
        String loopViolation = LoopFlowRule.violation(nodeTypesOf(workflowNodeParams), loopEdgesOf(workflowEdgeParams));
        if(loopViolation != null) {
            return badRequest(loopViolation);
        }

        // 병합 노드의 설정도 저장을 시작하기 전에 본다
        Map<String, MergeSettings> mergeSettings = new LinkedHashMap<>();
        String invalidMerge = validateMerges(workflowNodeParams, workflowMergeParams, mergeSettings);
        if(invalidMerge != null) {
            return badRequest(invalidMerge);
        }

        // 워크플로우 실행 노드도 저장을 시작하기 전에 본다 (엔티티를 고친 뒤에 막으면 트랜잭션이 그대로 커밋된다).
        ResponseEntity<?> invalidCall = validateWorkflowCalls(applicationId, workflowCode, workflowNodeParams);
        if(invalidCall != null) {
            return invalidCall;
        }

        Workflow workflow;

        if (id == null) {
            workflow = Workflow.builder()
                    .applicationId(applicationId)
                    .workflowCode((String) workflowParams.get("workflowCode"))
                    .displayName((String) workflowParams.get("displayName"))
                    .note((String) workflowParams.get("note"))
                    .useAuthValidation((Boolean) workflowParams.get("useAuthValidation"))
                    .build();
        }
        else {
            workflow = existing;

            // 워크플로우 코드는 생성 후 바꾸지 않는다. 요청에 다른 코드가 와도 무시한다.
            workflow.update(
                    (String) workflowParams.get("displayName"),
                    (String) workflowParams.get("note"),
                    (Boolean) workflowParams.get("useAuthValidation")
            );
        }

        Workflow savedWorkflow = repository.save(workflow);

        workflowNodeRepository.deleteByWorkflowId(savedWorkflow.getId());

        int nodeSeq = 0;
        for(Map<String,Object> param : workflowNodeParams) {
            nodeSeq++;

            FunctionType functionType = FunctionType.valueOf((String) param.get("functionType"));
            String nodeId = resolveNodeId((String) param.get("nodeId"), nodeSeq);
            MessageType requestMessageType = NodeMessagePolicy.resolveIn(functionType, MessageType.of(param.get("requestMessageType")));
            MessageType responseMessageType = NodeMessagePolicy.resolveOut(functionType, MessageType.of(param.get("responseMessageType")));

            WorkflowNode workflowNode = WorkflowNode.builder()
                    .workflowId(savedWorkflow.getId())
                    .nodeId(nodeId)
                    // 조건분기/에러메시지 노드는 별도로 만들어둔 기능이 없으므로 노드 식별자를 기능명으로 대신 채운다.
                    .functionName(resolveFunctionName((String) param.get("functionName"), functionType, nodeId))
                    .functionType(functionType)
                    .orderNum((Integer) param.get("orderNum"))
                    .isLogging((Boolean) param.get("isLogging"))
                    // 메시지ID 는 메시지선택(SELECT)일 때만 쓴다. 없음/모든메시지면 비워 둔다
                    .requestMessageId(MessageType.SELECT.equals(requestMessageType) ? blankToNull((String) param.get("requestMessageId")) : null)
                    .responseMessageId(MessageType.SELECT.equals(responseMessageType) ? blankToNull((String) param.get("responseMessageId")) : null)
                    .requestMessageType(requestMessageType)
                    .responseMessageType(responseMessageType)
                    // 캔버스 배치는 빌더 화면에서만 쓰는 값이라 없으면 없는 대로 저장한다.
                    .positionX(DataTypeUtil.valueIntegerOf(param.get("positionX")))
                    .positionY(DataTypeUtil.valueIntegerOf(param.get("positionY")))
                    .build();

            workflowNodeRepository.save(workflowNode);
        }

        workflowEdgeRepository.deleteByWorkflowId(savedWorkflow.getId());

        if(workflowEdgeParams != null) {
            int edgeSeq = 0;
            for(Map<String,Object> param : workflowEdgeParams) {
                WorkflowEdge workflowEdge = WorkflowEdge.builder()
                        .workflowId(savedWorkflow.getId())
                        .sourceNodeId((String) param.get("sourceNodeId"))
                        .targetNodeId((String) param.get("targetNodeId"))
                        .branchType(resolveBranchType((String) param.get("branchType")))
                        .branchId((String) param.get("branchId"))
                        .orderNum(param.get("orderNum") == null ? edgeSeq : (Integer) param.get("orderNum"))
                        .build();

                workflowEdgeRepository.save(workflowEdge);

                edgeSeq++;
            }
        }

        workflowConditionRepository.deleteByWorkflowId(savedWorkflow.getId());

        if(workflowConditionParams != null) {
            int conditionSeq = 0;
            for(Map<String,Object> param : workflowConditionParams) {
                WorkflowCondition workflowCondition = WorkflowCondition.builder()
                        .workflowId(savedWorkflow.getId())
                        .nodeId((String) param.get("nodeId"))
                        .branchId((String) param.get("branchId"))
                        .conditionExpression((String) param.get("conditionExpression"))
                        .orderNum(param.get("orderNum") == null ? conditionSeq : (Integer) param.get("orderNum"))
                        .build();

                workflowConditionRepository.save(workflowCondition);

                conditionSeq++;
            }
        }

        workflowErrorResponseRepository.deleteByWorkflowId(savedWorkflow.getId());

        if(workflowErrorResponseParams != null) {
            for(Map<String,Object> param : workflowErrorResponseParams) {
                WorkflowErrorResponse workflowErrorResponse = WorkflowErrorResponse.builder()
                        .workflowId(savedWorkflow.getId())
                        .nodeId((String) param.get("nodeId"))
                        .status(DataTypeUtil.valueIntegerOf(param.get("status")))
                        .code((String) param.get("code"))
                        .message((String) param.get("message"))
                        .contents((String) param.get("contents"))
                        .build();

                workflowErrorResponseRepository.save(workflowErrorResponse);
            }
        }

        workflowMergeRepository.deleteByWorkflowId(savedWorkflow.getId());
        mergeSettings.forEach((nodeId, settings) -> workflowMergeRepository.save(WorkflowMerge.of(savedWorkflow.getId(), nodeId, settings)));

        workflowPermissionRepository.deleteByWorkflowId(savedWorkflow.getId());

        for(Map<String,Object> param : workflowPermissionParams) {
            WorkflowPermission workflowPermission = WorkflowPermission.builder()
                    .permissionCode((String) param.get("permissionCode"))
                    .workflow(savedWorkflow)
                    .build();

            workflowPermissionRepository.save(workflowPermission);
        }

        // IP 접근제어. 매핑한 IP 그룹이 없으면 IP 제한을 쓰지않는 워크플로우가 된다.
        workflowIpGroupRepository.deleteByWorkflowId(savedWorkflow.getId());

        if(workflowIpGroupParams != null) {
            for(Map<String,Object> param : workflowIpGroupParams) {
                WorkflowIpGroup workflowIpGroup = WorkflowIpGroup.builder()
                        .ipGroupCode((String) param.get("ipGroupCode"))
                        .workflow(savedWorkflow)
                        .build();

                workflowIpGroupRepository.save(workflowIpGroup);
            }
        }

        // 도메인 접근제어. 매핑한 도메인이 없으면 도메인 제한을 쓰지않는 워크플로우가 된다.
        workflowDomainRepository.deleteByWorkflowId(savedWorkflow.getId());

        if(workflowDomainParams != null) {
            for(Map<String,Object> param : workflowDomainParams) {
                String domain = (String) param.get("domain");

                if(domain == null || domain.isBlank()) {
                    continue;
                }

                WorkflowDomain workflowDomain = WorkflowDomain.builder()
                        .domain(domain.trim().toLowerCase(Locale.ROOT))
                        .workflow(savedWorkflow)
                        .build();

                workflowDomainRepository.save(workflowDomain);
            }
        }

        return ResponseEntity.ok(savedWorkflow);
    }

    /**
     * 워크플로우 실행(WORKFLOW) 노드 검사. 실행할 워크플로우가 이 애플리케이션에 있어야 하고,
     * 자기 자신이나 자기를 (거쳐서) 실행하는 워크플로우를 실행하면 순환 호출이 되므로 막는다.
     */
    private ResponseEntity<?> validateWorkflowCalls(String applicationId, String workflowCode, List<Map<String,Object>> workflowNodeParams) {
        List<String> callees = new ArrayList<>();
        for(Map<String,Object> param : (workflowNodeParams == null ? List.<Map<String,Object>>of() : workflowNodeParams)) {
            if(!FunctionType.WORKFLOW.name().equals(param.get("functionType"))) {
                continue;
            }

            String callee = (String) param.get("functionName");
            if(callee == null || callee.isBlank()) {
                return badRequest("워크플로우 실행 노드에 실행할 워크플로우를 선택하세요.");
            }
            if(callee.equals(workflowCode)) {
                return badRequest("워크플로우 실행 노드에서 자기 자신을 실행할 수 없습니다. [" + callee + "]");
            }
            if(repository.findByApplicationIdAndWorkflowCode(applicationId, callee).isEmpty()) {
                return badRequest("워크플로우 실행 노드가 가리키는 워크플로우가 없습니다. [" + callee + "]");
            }
            callees.add(callee);
        }

        if(callees.isEmpty()) {
            return null;
        }

        WorkflowCallGraph graph = loadCallGraph(applicationId);
        graph.replace(workflowCode, callees);

        List<String> cycle = graph.findCycle(workflowCode);
        if(!cycle.isEmpty()) {
            return badRequest("워크플로우 실행 노드가 순환 호출됩니다. [" + WorkflowCallGraph.format(cycle) + "]");
        }

        return null;
    }

    private WorkflowCallGraph loadCallGraph(String applicationId) {
        WorkflowCallGraph graph = new WorkflowCallGraph();
        for(Object[] call : workflowNodeRepository.findWorkflowCalls(applicationId, FunctionType.WORKFLOW)) {
            graph.add((String) call[0], (String) call[1]);
        }
        return graph;
    }

    /**
     * 워크플로우 실행 노드의 호출관계. 빌더가 순환이 되는 워크플로우를 선택 목록에서 막는 데 쓴다.
     * calls: 호출하는 워크플로우코드 -> 실행하는 워크플로우코드들
     */
    @GetMapping("/calls")
    public ResponseEntity<?> calls(@PathVariable("applicationId") String applicationId) {
        Map<String, List<String>> calls = new TreeMap<>();
        for(Object[] call : workflowNodeRepository.findWorkflowCalls(applicationId, FunctionType.WORKFLOW)) {
            calls.computeIfAbsent((String) call[0], key -> new ArrayList<>()).add((String) call[1]);
        }

        return ResponseEntity.ok(Map.of("calls", calls));
    }

    /**
     * 병합(MERGE) 노드마다 설정이 하나 있어야 하고, Input 1(IN 메시지) / Input 2 / 결과(OUT 메시지)와 방식별 값이 모두 있어야 한다.
     * 문제가 없으면 null 을 돌려주고, 노드ID 별로 정리한 설정을 settings 에 담는다. 병합 노드가 아닌 노드의 설정은 버린다.
     */
    private static String validateMerges(List<Map<String,Object>> workflowNodeParams, List<Map<String,Object>> workflowMergeParams,
                                         Map<String, MergeSettings> settings) {
        Map<String, Map<String,Object>> mergeParamsByNode = new HashMap<>();
        for(Map<String,Object> param : (workflowMergeParams == null ? List.<Map<String,Object>>of() : workflowMergeParams)) {
            if(param.get("nodeId") != null) {
                mergeParamsByNode.put(String.valueOf(param.get("nodeId")), param);
            }
        }

        int nodeSeq = 0;
        for(Map<String,Object> node : (workflowNodeParams == null ? List.<Map<String,Object>>of() : workflowNodeParams)) {
            nodeSeq++;
            if(!FunctionType.MERGE.name().equals(node.get("functionType"))) {
                continue;
            }
            String nodeId = resolveNodeId((String) node.get("nodeId"), nodeSeq);
            String label = "병합 노드 [" + nodeId + "] : ";

            if(blankToNull((String) node.get("requestMessageId")) == null) {
                return label + "Input 1 메시지를 고르세요.";
            }
            if(blankToNull((String) node.get("responseMessageId")) == null) {
                return label + "결과를 담을 메시지(OUT)를 입력하세요.";
            }

            Map<String,Object> param = mergeParamsByNode.get(nodeId);
            if(param == null) {
                return label + "병합 설정이 없습니다.";
            }

            MergeSettings merge;
            try {
                merge = MergeSettings.fromRequest(param);
            }
            catch (IllegalArgumentException e) {
                return label + e.getMessage();
            }

            String violation = merge.violation();
            if(violation != null) {
                return label + violation;
            }
            settings.put(nodeId, merge);
        }
        return null;
    }

    /**
     * 노드 종류마다 쓸 수 있는 IN/OUT 메시지 유형만 받는다 (NodeMessagePolicy). 비어 있으면 기본값으로 저장한다.
     */
    private ResponseEntity<?> validateMessageTypes(List<Map<String,Object>> workflowNodeParams) {
        for(Map<String,Object> param : (workflowNodeParams == null ? List.<Map<String,Object>>of() : workflowNodeParams)) {
            FunctionType functionType;
            MessageType in;
            MessageType out;
            try {
                functionType = FunctionType.valueOf((String) param.get("functionType"));
                in = MessageType.of(param.get("requestMessageType"));
                out = MessageType.of(param.get("responseMessageType"));
            }
            catch (IllegalArgumentException | NullPointerException e) {
                return badRequest("노드 설정 값이 올바르지 않습니다. [" + param.get("nodeId") + "] " + e.getMessage());
            }
            if(in != null && !NodeMessagePolicy.allowedIn(functionType).contains(in)) {
                return badRequest("이 노드 종류(" + functionType + ")는 IN 메시지 유형 " + in + " 을(를) 쓸 수 없습니다. [" + param.get("nodeId") + "]");
            }
            if(out != null && !NodeMessagePolicy.allowedOut(functionType).contains(out)) {
                return badRequest("이 노드 종류(" + functionType + ")는 OUT 메시지 유형 " + out + " 을(를) 쓸 수 없습니다. [" + param.get("nodeId") + "]");
            }
        }
        return null;
    }

    private static Map<String, String> nodeTypesOf(List<Map<String,Object>> workflowNodeParams) {
        Map<String, String> nodeTypes = new LinkedHashMap<>();
        for(Map<String,Object> param : (workflowNodeParams == null ? List.<Map<String,Object>>of() : workflowNodeParams)) {
            Object nodeId = param.get("nodeId");
            if(nodeId != null && !String.valueOf(nodeId).isBlank()) {
                nodeTypes.put(String.valueOf(nodeId), String.valueOf(param.get("functionType")));
            }
        }
        return nodeTypes;
    }

    private static List<LoopFlowRule.Edge> loopEdgesOf(List<Map<String,Object>> workflowEdgeParams) {
        List<LoopFlowRule.Edge> edges = new ArrayList<>();
        for(Map<String,Object> param : (workflowEdgeParams == null ? List.<Map<String,Object>>of() : workflowEdgeParams)) {
            edges.add(new LoopFlowRule.Edge((String) param.get("sourceNodeId"), (String) param.get("targetNodeId"),
                    param.get("branchType") == null ? "DEFAULT" : String.valueOf(param.get("branchType"))));
        }
        return edges;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String resolveNodeId(String nodeId, int nodeSeq) {
        return (nodeId == null || nodeId.isBlank()) ? "node-" + nodeSeq : nodeId;
    }

    private static String resolveFunctionName(String functionName, FunctionType functionType, String nodeId) {
        if(functionName != null && !functionName.isBlank()) {
            return functionName;
        }

        boolean isControlNode = FunctionType.CONDITION.equals(functionType) || FunctionType.ERROR_MESSAGE.equals(functionType)
                || FunctionType.LOOP.equals(functionType) || FunctionType.MERGE.equals(functionType);

        return isControlNode ? nodeId : functionName;
    }

    private static BranchType resolveBranchType(String branchType) {
        return (branchType == null || branchType.isBlank()) ? BranchType.DEFAULT : BranchType.valueOf(branchType);
    }

    @Transactional
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        Workflow workflow = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        // 다른 워크플로우의 실행 노드가 가리키고 있으면 그 워크플로우가 조용히 깨지므로 지우지 않는다.
        Set<String> callers = new TreeSet<>();
        for(Object[] call : workflowNodeRepository.findWorkflowCalls(applicationId, FunctionType.WORKFLOW)) {
            if(workflow.getWorkflowCode().equals(call[1]) && !workflow.getWorkflowCode().equals(call[0])) {
                callers.add((String) call[0]);
            }
        }
        if(!callers.isEmpty()) {
            return badRequest("다른 워크플로우의 워크플로우 실행 노드가 사용중이라 삭제할 수 없습니다. " + callers);
        }

        workflowNodeRepository.deleteByWorkflowId(workflow.getId());
        workflowEdgeRepository.deleteByWorkflowId(workflow.getId());
        workflowConditionRepository.deleteByWorkflowId(workflow.getId());
        workflowErrorResponseRepository.deleteByWorkflowId(workflow.getId());
        workflowMergeRepository.deleteByWorkflowId(workflow.getId());
        workflowPermissionRepository.deleteByWorkflowId(workflow.getId());
        workflowIpGroupRepository.deleteByWorkflowId(workflow.getId());
        workflowDomainRepository.deleteByWorkflowId(workflow.getId());
        repository.deleteById(workflow.getId());

        return new ResponseEntity<>(HttpStatus.OK);
    }

    @GetMapping("")
    public ResponseEntity<?> get(@PathVariable("applicationId") String applicationId) {
        List<Workflow> results = repository.findByApplicationId(applicationId);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> get(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id) {
        Workflow results = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @PostMapping("")
    public ResponseEntity<?> create(@PathVariable("applicationId") String applicationId, @RequestBody Map<String,Object> params) {
        String displayName = (String) params.get("displayName");
        if(displayName == null || displayName.isBlank()) {
            return badRequest("워크플로우 이름을 입력하세요.");
        }

        ResponseEntity<?> invalidCode = validateNewCode(applicationId, (String) params.get("workflowCode"));
        if(invalidCode != null) {
            return invalidCode;
        }

        Workflow workflowBuilder = Workflow.builder()
                .applicationId(applicationId)
                .workflowCode((String) params.get("workflowCode"))
                .displayName((String) params.get("displayName"))
                .note((String) params.get("note"))
                .useAuthValidation((Boolean) params.get("useAuthValidation"))
                .build();

        Workflow results = repository.save(workflowBuilder);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateService(@PathVariable("applicationId") String applicationId, @PathVariable("id") Long id, @RequestBody Map<String,Object> params) {
        Workflow workflowBuilder = repository.findById(id)
                .filter(owned -> applicationId.equals(owned.getApplicationId()))
                .orElseThrow(RuntimeException::new);

        String displayName = (String) params.get("displayName");
        if(displayName == null || displayName.isBlank()) {
            return badRequest("워크플로우 이름을 입력하세요.");
        }

        // 워크플로우 코드는 생성 후 바꾸지 않는다.
        workflowBuilder.update(
                displayName,
                (String) params.get("note"),
                (Boolean) params.get("useAuthValidation")
        );

        Workflow results = repository.save(workflowBuilder);

        return new ResponseEntity<>(results, HttpStatus.OK);
    }

    // 새 워크플로우의 코드 형식과 중복을 본다. 문제가 없으면 null.
    private ResponseEntity<?> validateNewCode(String applicationId, String workflowCode) {
        if(workflowCode == null || workflowCode.isBlank()) {
            return badRequest("워크플로우 ID를 입력하세요.");
        }

        if(!Workflow.isValidCode(workflowCode)) {
            return badRequest("워크플로우 ID는 영문으로 시작하고 영문, 숫자, _ 만 사용할 수 있습니다(100자 이하). [" + workflowCode + "]");
        }

        if(repository.findByApplicationIdAndWorkflowCode(applicationId, workflowCode).isPresent()) {
            return badRequest("이미 사용중인 워크플로우 ID입니다. [" + workflowCode + "]");
        }

        return null;
    }

    private ResponseEntity<?> badRequest(String message) {
        return new ResponseEntity<>(Map.of("message", message), HttpStatus.BAD_REQUEST);
    }
}
