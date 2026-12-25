# REST_CLIENT (외부 REST 호출)

`functionName` = REST 클라이언트 이름 (`workflow/rest-client/{clientName}.json`). IN 행마다 호출한다.

```json
{
  "kind": "RestClient", "version": 1,
  "clientName": "WEATHER_GET",
  "displayName": "날씨 조회",
  "dataSourceName": "WEATHER_API",
  "method": "GET",
  "path": "/v1/weather/{city}",
  "contentType": "APPLICATION_JSON",
  "bodyMessageFormat": "OBJECT",
  "queryParams": [ { "paramName": "lang", "valueType": "INPUT_VALUE", "inputValue": "ko" } ],
  "headers": [],
  "body": []
}
```

- `dataSourceName` = REST 서버 데이터소스(기본 URL). `path` 의 `{name}` 은 IN 행의 같은 이름 필드.
- `valueType`: `PARAM_VALUE`(IN 행의 같은 이름 필드), `INPUT_VALUE`(고정값 `inputValue`).
- `contentType`: APPLICATION_JSON / APPLICATION_FORM_URLENCODED / TEXT_PLAIN. `bodyMessageFormat`: OBJECT / ARRAY.
- `body[]`: `{paramName, parentParamName, dataType(NUMBER/STRING/BOOLEAN/ARRAY/OBJECT), valueType, inputValue, orderNum}`.
- 응답 JSON 이 OUT 메시지 행이 된다. 2xx 가 아니면 노드 실패.
