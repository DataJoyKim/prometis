# REST API

워크플로우를 `/{applicationId}/rest/{path}` 의 REST 엔드포인트로 공개한다. 파일: `rest-api/{apiCode}.json`.

```json
{
  "kind": "RestApi", "version": 1,
  "apiCode": "EMP_GET",
  "displayName": "사원 조회",
  "httpMethod": "GET",
  "path": "/employees/{empId}",
  "workflowCode": "EMP_DETAIL",
  "bodyDataType": null, "bodyMessageId": null,
  "description": null,
  "enabled": true,
  "responseType": "JSON",
  "responseMessageId": "empDetail",
  "responseDataType": "OBJECT",
  "fileMessageId": null, "fileContentKey": null, "fileContentEncoding": null,
  "fileNameKey": null, "fileName": null, "fileContentTypeKey": null,
  "parameters": [
    { "paramIn": "PATH", "paramKey": "p1", "parentKey": null, "name": "empId", "dataType": "STRING",
      "required": true, "defaultValue": null, "messageId": "detailParam", "mappingKey": "emp_id",
      "description": "사번", "orderNum": 1 }
  ]
}
```

- `httpMethod`: GET/POST/PUT/DELETE. 같은 메소드+경로는 하나만. `apiCode` 는 서버 전체에서 유일.
- 파라미터 `paramIn`: PATH/QUERY/HEADER/BODY 는 요청에서 읽어 `messageId` 메시지의 `mappingKey`(없으면 name) 필드로 넣는다. PATH/QUERY/HEADER 와 BODY OBJECT 필드는 메시지당 한 행에 모인다. BODY ARRAY 는 행 여러 개가 된다.
- `dataType`: STRING/INTEGER/NUMBER/BOOLEAN/OBJECT/ARRAY. BODY 의 중첩은 `paramKey`/`parentKey`(파라미터마다 유일한 키)로 트리를 만든다.
- 응답: `responseMessageId` 메시지만 `contents` 로 돌려준다(메시지 ID 키 없이). `responseDataType` ARRAY = 모든 행, OBJECT = 첫 행. `paramIn: RESPONSE` 파라미터로 응답 필드를 고르고 이름을 바꿀 수 있다(`mappingKey` = 원래 컬럼).
- 인증/권한은 감싼 워크플로우 설정을 따른다.
