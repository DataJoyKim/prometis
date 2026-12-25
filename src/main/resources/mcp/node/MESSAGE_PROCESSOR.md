# MESSAGE_PROCESSOR (메시지 처리 스크립트)

`functionName` = 메시지 프로세서 이름 (`workflow/message/{processorName}/metadata.json` + `script.js`). 작성 규칙은 `get_guide(topic=script)`.

```json
{ "kind": "MessageProcessor", "version": 1, "processorName": "EMP_PAY_CALC", "displayName": "급여 계산", "processorType": "SCRIPT" }
```

- IN/OUT 모두 SELECT, ALL, NONE 가능. 여러 메시지를 합치거나 나누려면 ALL.
- 여러 워크플로우에서 다시 쓸 계산이면 CODE 노드를 쓴다.
