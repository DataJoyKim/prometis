# 워크플로우

요청을 처리하는 단위다. 화면 버튼, REST API, 스케줄러가 모두 워크플로우를 실행한다.
파일: `workflow/workflow/{workflowCode}.json`. `workflowCode` 는 영문으로 시작, 영문·숫자·`_`, 100자 이내.

## 메시지

노드끼리는 메시지로 데이터를 주고받는다. 메시지 = 메시지 ID + 행 배열, 행 = `{컬럼: 값}`.
요청 body 의 메시지가 처음 저장소에 담기고, 노드는 `requestMessageId`(IN)로 읽고 `responseMessageId`(OUT)로 쓴다. 노드들이 쓴 메시지가 응답 `contents` 가 된다.

```json
요청 POST /{applicationId}/workflow
{ "header": { "workflowCode": "EMP_LIST", "objectCode": "EMP_VIEW" },
  "body":   { "searchParam": [ { "keyword": "개발" } ] } }
응답
{ "status": 200, "code": "S001", "resultType": "SUCCESS", "message": "처리완료 되었습니다.",
  "contents": { "empList": [ { "emp_id": "E001" } ] } }
```

메시지 유형(`requestMessageType`/`responseMessageType`): `SELECT`(메시지 ID 하나), `ALL`(저장소 전체 `{id: rows}`), `NONE`. 노드 종류마다 쓸 수 있는 값이 정해져 있다 (`get_node_spec`). SELECT 가 아니면 메시지 ID 는 비운다.

## 문서

```json
{
  "kind": "Workflow", "version": 1,
  "workflowCode": "EMP_LIST",
  "displayName": "사원 목록 조회",
  "note": null,
  "useAuthValidation": true,
  "permissions": ["VALID_PASS"],
  "ipGroups": [], "domains": [],
  "nodes": [
    { "nodeId": "n1", "functionType": "SQL", "functionName": "EMP_LIST",
      "errorResolveType": null, "orderNum": 1, "isLogging": null,
      "requestMessageId": "searchParam", "responseMessageId": "empList",
      "requestMessageType": "SELECT", "responseMessageType": "SELECT",
      "positionX": 80, "positionY": 120 }
  ],
  "edges": [],
  "conditions": [],
  "errorResponses": []
}
```

- `permissions`: 실행할 수 있는 권한 코드(`list_permissions`). `VALID_PASS` = 로그인한 누구나. `useAuthValidation: true` 이면 권한이 하나 이상 있어야 실행된다.
- `nodeId`: 워크플로우 안에서 유일한 문자열. 연결선과 조건이 이것으로 노드를 가리킨다.
- `positionX/Y`: 빌더 캔버스 위치(px). 실행과 무관. 왼쪽→오른쪽으로 240px 간격, 분기는 아래로 160px.
- `orderNum`: 표시 순서일 뿐 실행 순서가 아니다.

## 흐름 (edges)

```json
{ "sourceNodeId": "n1", "targetNodeId": "n2", "branchType": "DEFAULT", "branchId": null, "orderNum": 1 }
```

- 들어오는 연결선이 없는 노드에서 시작한다. 시작 노드는 하나여야 한다. 나가는 연결선이 없으면 끝난다.
- `branchType`: `DEFAULT`(다음), `CASE`(조건 가지, `branchId` 필요), `ELSE`(조건 else), `EACH`(반복 본문, LOOP 에서만).
- 한 포트(source + branchType + branchId)에서 나가는 연결선은 하나. 들어오는 연결선은 여러 개여도 된다.
- 노드가 하나뿐이면 `edges` 는 빈 배열.

## 조건분기 (conditions)

CONDITION 노드 하나에 `if`/`else if` 마다 한 행. `orderNum` 순서로 판정, 처음 참인 가지의 `CASE` 연결선으로 간다. 모두 거짓이면 `ELSE` 연결선.

```json
{ "nodeId": "c1", "branchId": "b1", "conditionExpression": "params.length > 0", "orderNum": 1 }
```

## 에러 응답 (errorResponses)

ERROR_MESSAGE 노드마다 한 행. 닿으면 흐름을 멈추고 이 오류를 응답한다. `status` 는 HTTP 상태(4xx/5xx 아니면 400), `contents` 는 응답에 함께 담을 메시지 ID(쉼표 구분).

```json
{ "nodeId": "e1", "status": 404, "code": "E-EMP-001", "message": "사원이 없습니다.", "contents": null }
```

## 한도

노드 실행 1000회/실행, 호출 깊이 10, 반복 행 1000, 병합 결과 100000행, 스크립트 1회 실행 시간 제한.
