# 쿼리와 엔티티 (데이터베이스 다루기)

데이터베이스는 데이터소스(`list_datasources`)를 이름으로만 참조한다. 테이블과 컬럼은 `get_table_schema` 로 확인한 실제 이름을 쓴다.

## 쿼리 (SQL 노드)

`workflow/query/{queryName}/metadata.json` + `query.sql`.

```json
{
  "kind": "Query", "version": 1,
  "queryName": "EMP_LIST",
  "displayName": "사원 목록",
  "dataSourceName": "MAIN_DB",
  "params": [
    { "paramName": "keyword", "paramType": "STRING", "autoValueType": "DEFAULT", "inOut": "IN" }
  ]
}
```

```sql
SELECT emp_id, emp_name, dept_name
  FROM emp
 WHERE (#{keyword} IS NULL OR #{keyword} = '' OR emp_name LIKE CONCAT('%', #{keyword}, '%'))
 ORDER BY emp_id
```

- 파라미터는 `#{이름}` 으로 쓰고, 쓰는 이름은 모두 `params` 에 등록한다 (등록하지 않은 `#{x}` 는 SQL 오류). 같은 이름을 여러 번 써도 된다.
- `paramType`: STRING / NUMBER / DATE. `autoValueType`: DEFAULT (필수). `inOut`: IN. 값은 IN 메시지 행의 같은 이름 필드에서 온다(없으면 null).
- 동적 SQL(조건부 WHERE)은 없다. 선택 조건은 위처럼 `IS NULL OR` 로 쓴다.
- SQL 노드는 IN 행마다 한 번 실행하고 결과를 이어 붙인다. **IN 행이 없으면 실행하지 않는다** — 조건 없는 조회도 IN 메시지에 빈 행 하나(`[{}]`)가 필요하다.
- SELECT 결과 컬럼명이 OUT 메시지의 필드명이다. 화면 시트의 `field` 와 맞춘다 (별칭 `AS` 활용).
- INSERT/UPDATE/DELETE 도 된다 (결과는 빈 목록). 문장 하나만, 끝에 `;` 를 붙이지 않는다.
- 데이터베이스 종류(databaseKind: MYSQL, MARIADB, ORACLE, MSSQL)에 맞는 문법을 쓴다. 위 `CONCAT` 은 MySQL/MariaDB.

## 엔티티 (ENTITY 노드)

테이블 하나의 CRUD 를 컬럼 정의로 만든다. `workflow/entity/{entityName}.json`. 저장 화면(시트 C/U/D)에 맞다.

```json
{
  "kind": "Entity", "version": 1,
  "entityName": "EMP",
  "displayName": "사원",
  "dataSourceName": "MAIN_DB",
  "tableName": "emp",
  "columns": [
    { "columnName": "emp_id", "displayName": "사번", "orderNum": 1, "useKey": true, "columnType": "STRING",
      "selectWhereType": "COMPARE_NOT_REQUIRED", "selectWhereCompareOperator": "=",
      "selectOrderByNum": 1, "selectOrderBySortOrder": "ASC",
      "insertAutoValueType": null, "insertAutoValue": null, "insertNullResolveType": "EXCEPTION",
      "updateAutoValueType": null, "updateAutoValue": null, "updateNullResolveType": "EXCEPTION",
      "deleteAutoValueType": null, "deleteAutoValue": null },
    { "columnName": "emp_name", "displayName": "이름", "orderNum": 2, "useKey": false, "columnType": "STRING",
      "selectWhereType": null, "selectWhereCompareOperator": null,
      "selectOrderByNum": null, "selectOrderBySortOrder": null,
      "insertAutoValueType": null, "insertAutoValue": null, "insertNullResolveType": "SET_NULL",
      "updateAutoValueType": null, "updateAutoValue": null, "updateNullResolveType": "SET_NULL",
      "deleteAutoValueType": null, "deleteAutoValue": null }
  ]
}
```

- IN 행마다 `_status`(C/R/U/D)로 INSERT/SELECT/UPDATE/DELETE 를 만든다. 화면 시트의 `getData` 는 바뀐 행에 `_status` 를 붙여 준다.
- `useKey: true` 컬럼이 키다. UPDATE/DELETE 는 키가 없거나 값이 비면 거부된다.
- `columnType`: STRING / NUMBER / DATE / DATETIME.
- 빈 값 처리 `insertNullResolveType`/`updateNullResolveType`: SET_NULL(null 저장), EXCLUDE_QUERY(문장에서 뺌, 자동증가 키), EXCEPTION(거부).
- `selectWhereType`: COMPARE_REQUIRED(값 필수) / COMPARE_NOT_REQUIRED(값 있을 때만 조건) / null(조건 아님).
