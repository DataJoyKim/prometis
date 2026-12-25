# CONDITION (조건분기)

`functionName` 은 빈 문자열(`""`)로 둔다. IN(SELECT) 메시지의 행 배열이 조건식의 `params` 다. OUT 은 NONE.

- 워크플로우 `conditions` 에 가지마다 `{nodeId, branchId, conditionExpression, orderNum}` 한 행.
- 연결선: 가지마다 `branchType: "CASE"` + 같은 `branchId`, 아무것도 맞지 않을 때는 `branchType: "ELSE"` (branchId null).
- `orderNum` 순서로 판정해 처음 참인 가지만 따라간다. 가지 않은 쪽 노드는 실행되지 않는다.

```json
"conditions": [ { "nodeId": "c1", "branchId": "found", "conditionExpression": "params.length > 0", "orderNum": 1 } ],
"edges": [
  { "sourceNodeId": "c1", "targetNodeId": "n3", "branchType": "CASE", "branchId": "found", "orderNum": 1 },
  { "sourceNodeId": "c1", "targetNodeId": "e1", "branchType": "ELSE", "branchId": null, "orderNum": 2 }
]
```

조건식 문법은 `get_guide(topic=script)`.
