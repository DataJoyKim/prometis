# 목록 조회 + 저장 화면

검색어로 테이블을 조회해 시트에 보여주고, 시트에서 추가·수정·삭제한 행을 저장하는 표준 관리 화면.

## 구성

| 파일 | 역할 |
|---|---|
| `workflow/query/EMP_LIST/` | 검색 쿼리. 검색어가 비면 전체 |
| `workflow/entity/EMP.json` | 저장용 엔티티 (시트의 `_status` C/U/D) |
| `workflow/workflow/EMP_LIST.json` | 조회: `searchParam` → SQL → `empList` |
| `workflow/workflow/EMP_SAVE.json` | 저장: `empList`(시트의 바뀐 행) → ENTITY → `empSaved` |
| `view/view-object/EMP_VIEW/` | 화면: 검색 입력 + 버튼 + 시트, 액션 4개 |
| `view/menu/EMP_MENU.json` | 메뉴 |

## 흐름

1. 화면이 열릴 때(`search` 의 `initOrder: 1`)와 조회 버튼을 누를 때 → SCRIPT 액션 `search` 가 검색어를 `global._message.searchParam` 에 넣고 `searchWorkflow` 를 부른다.
2. WORKFLOW 액션 `searchWorkflow` → 워크플로우 `EMP_LIST` → 결과 `empList` 를 시트(`dataProvider: empList`)에 그린다.
3. 저장 버튼 → WORKFLOW 액션 `save` 가 시트의 바뀐 행을 `empList` 로 `EMP_SAVE` 에 보내고, 끝나면 `search` 로 다시 조회한다.

## 바꿀 것

- `MAIN_DB` → `list_datasources` 의 데이터베이스 이름. 테이블·컬럼(`emp`, `emp_id`, ...)은 `get_table_schema` 결과로.
- `EMP_` 접두어와 화면/메뉴 이름. 메뉴 `parentMenuCd`·`permissions` 는 `list_metadata(kind=Menu)`·`list_permissions` 로.
- 화면 `codes` 의 `USE_YN` 은 공통코드다 (`list_metadata(kind=CommonCodeKind)`). 없으면 만들거나 combo 대신 text 컬럼으로.
- 이 예시의 `datasource/` 파일은 검증용 자리표시자다. 실제 저장소에는 보내지 않는다.
