# ERROR_MESSAGE (에러 응답)

`functionName` 은 빈 문자열(`""`)로 둔다. 닿으면 흐름을 멈추고 오류를 응답한다(뒤에 연결선이 있어도). OUT 은 NONE.

- 워크플로우 `errorResponses` 에 `{nodeId, status, code, message, contents}` 한 행이 있어야 한다.
- `status` 는 HTTP 상태로도 쓰인다. 4xx/5xx 가 아니면 400.
- IN(SELECT) 메시지와 `contents`(쉼표로 구분한 메시지 ID)의 메시지가 오류 응답에 함께 담긴다.
- 주로 CONDITION 의 가지 끝에 둔다 (예: 조회 결과가 없으면 404).
