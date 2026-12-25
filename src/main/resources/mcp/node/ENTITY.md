# ENTITY (엔티티 CRUD)

`functionName` = 엔티티 이름 (`workflow/entity/{entityName}.json`). 엔티티 작성은 `get_guide(topic=data)`.

- IN 행마다 `_status` 로 문장을 고른다: `C` INSERT, `R` SELECT, `U` UPDATE, `D` DELETE. 화면 시트 `getData` 가 바뀐 행에 `_status` 를 붙여 보낸다.
- 행의 같은 이름 필드가 컬럼 값이다. UPDATE/DELETE 는 키 컬럼(`useKey`) 값이 있어야 한다.
- 실패한 행은 `{_seq, errorCode, message}` 가 되고 나머지 행은 계속 실행된다. 하나라도 실패하면 노드 실패.
- 저장 화면에서 SQL 노드 여러 개 대신 엔티티 하나로 C/U/D 를 처리한다.
