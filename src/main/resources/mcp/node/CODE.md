# CODE (등록한 코드 실행)

`functionName` = 코드 이름 (`workflow/code/{codeName}/metadata.json` + `script.js`). 실행 규칙은 MESSAGE_PROCESSOR 와 같다 (`get_guide(topic=script)`).

```json
{ "kind": "CodeFunction", "version": 1, "codeName": "PAY_CALC", "displayName": "급여 계산" }
```

- `codeName`: 영문으로 시작, 영문·숫자·`_`·`-`, 100자 이내. 만든 뒤 바꿀 수 없다.
- 여러 노드·워크플로우가 같은 코드를 이름으로 쓴다. 코드를 고치면 모두에 반영된다.
