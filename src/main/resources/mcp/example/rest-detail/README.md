# 단건 조회 REST API (조건분기 + 에러 응답)

`GET /{applicationId}/rest/employees/{empId}` 로 사원 한 명을 돌려주고, 없으면 404 를 응답한다.

## 구성

| 파일 | 역할 |
|---|---|
| `workflow/query/EMP_DETAIL/` | 사번으로 한 건 조회 |
| `workflow/workflow/EMP_DETAIL.json` | SQL → CONDITION(결과 있음?) → 없으면 ERROR_MESSAGE(404) |
| `rest-api/EMP_GET.json` | PATH 파라미터 `empId` → 메시지 `detailParam.emp_id`, 응답 `empDetail` 첫 행(OBJECT) |

## 요점

- CONDITION 은 `conditions` 행과 `CASE` 연결선을 같은 `branchId` 로 잇는다. 아무 가지도 맞지 않으면 `ELSE` 연결선.
- `found` 가지는 다음 노드가 없어 그대로 끝난다 (응답 = `empDetail`). ERROR_MESSAGE 노드는 `errorResponses` 행이 필요하다.
- REST API 로 공개하는 워크플로우가 로그인 없이 불려야 하면 `useAuthValidation: false` 로 하고, 대신 IP 그룹·도메인 제한을 사용자와 정한다.
- `MAIN_DB`, 테이블·컬럼은 실제 이름으로 바꾼다. `datasource/` 파일은 검증용 자리표시자다.
