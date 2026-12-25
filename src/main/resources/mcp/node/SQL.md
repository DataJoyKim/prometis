# SQL (쿼리 실행)

`functionName` = 쿼리 이름 (`workflow/query/{queryName}/`). 쿼리 작성은 `get_guide(topic=data)`.

- IN 메시지의 **행마다** 쿼리를 한 번 실행하고 결과를 이어 붙인다 (`_seq` 로 몇 번째 IN 행의 결과인지 표시). IN 행이 없으면 실행하지 않는다 — 조건 없는 조회도 `[{}]` 한 행이 필요하다.
- 쿼리 파라미터 `#{name}` 은 IN 행의 같은 이름 필드 값. 없으면 null.
- 한 행이라도 실패하면 노드가 실패하고, 실패 행은 `{errorCode, message}` 로 남는다.
- SELECT 결과 컬럼이 OUT 메시지 필드가 된다.

```json
{ "nodeId": "n1", "functionType": "SQL", "functionName": "EMP_LIST",
  "requestMessageId": "searchParam", "responseMessageId": "empList",
  "requestMessageType": "SELECT", "responseMessageType": "SELECT", "positionX": 80, "positionY": 120 }
```
