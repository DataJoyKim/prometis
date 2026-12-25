# LOOP (반복)

`functionName` 은 빈 문자열(`""`)로 둔다. IN(SELECT) = 반복할 메시지, OUT(SELECT) = "지금 행"을 담을 메시지 ID (한 행짜리, 응답에 나가지 않음).

- `branchType: "EACH"` 연결선이 반복 본문의 첫 노드로 간다. 본문의 마지막 노드에서 다시 LOOP 노드로 `DEFAULT` 연결선을 이으면 "다음 행"이다.
- 모든 행이 끝나면 LOOP 노드의 `DEFAULT` 연결선("완료")으로 이어 간다.
- 본문 노드가 만든 메시지는 회차마다 새로 시작하고, 끝나면 모든 회차의 행이 이어 붙어 저장소와 응답에 들어간다.
- 본문은 닫혀 있다: 바깥에서 본문 노드로 들어오거나 본문에서 완료 쪽으로 나갈 수 없다 (validate_dsl ERROR).
- 행이 없으면 본문을 건너뛴다. 행 수 최대 1000.
- 메시지 ID 관례: `empList` → 지금 행 `empItem`.

```json
"nodes": [
  { "nodeId": "l1", "functionType": "LOOP", "functionName": "", "requestMessageId": "empList", "responseMessageId": "empItem",
    "requestMessageType": "SELECT", "responseMessageType": "SELECT", "positionX": 320, "positionY": 120 },
  { "nodeId": "n2", "functionType": "SQL", "functionName": "EMP_PAY_SAVE", "requestMessageId": "empItem", "responseMessageId": "paySaved",
    "requestMessageType": "SELECT", "responseMessageType": "SELECT", "positionX": 560, "positionY": 280 }
],
"edges": [
  { "sourceNodeId": "l1", "targetNodeId": "n2", "branchType": "EACH", "branchId": null, "orderNum": 1 },
  { "sourceNodeId": "n2", "targetNodeId": "l1", "branchType": "DEFAULT", "branchId": null, "orderNum": 2 }
]
```
