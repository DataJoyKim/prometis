# MERGE (병합)

`functionName` 은 빈 문자열(`""`)로 둔다. 두 메시지를 하나로 결합한다. IN(SELECT) = Input 1, `merges[].input2MessageId` = Input 2, OUT(SELECT) = 결과. 아직 없는 메시지는 빈 메시지로 본다.

워크플로우 문서에 `"merges"` 배열을 두고 병합 노드마다 한 행:

```json
"merges": [
  { "nodeId": "m1", "input2MessageId": "deptList", "mode": "MATCHING_FIELDS",
    "combineStrategy": "KEEP_INPUT1", "multipleMatches": "FIRST",
    "matchFields": [ { "input1Field": "dept_id", "input2Field": "dept_id" } ] }
]
```

| mode | 설명 | combineStrategy |
|---|---|---|
| MATCHING_FIELDS | 필드 값이 같은 행끼리 (SQL JOIN). 조건은 모두 AND | MATCHING_ONLY, NON_MATCHING_ONLY, ALL_RECORDS, KEEP_INPUT1, KEEP_INPUT2 |
| POSITION | 같은 순서의 행끼리 | KEEP_INPUT1, KEEP_INPUT2 |
| ALL_COMBINATIONS | 모든 조합 (CROSS JOIN) | null |

- `multipleMatches`: ALL / FIRST (MATCHING_FIELDS 만). 다른 모드에서는 null, `matchFields` 는 빈 배열.
- 비교는 타입까지 본다 (`"1001"` ≠ `1001`, 숫자끼리는 값 비교). null 은 어느 것과도 맞지 않는다.
- 결과 행: Input 1 필드 다음 Input 2 필드. 이름이 겹치는 Input 2 필드는 `input2_{이름}`. 결과 최대 100000행.
- 같은 데이터베이스면 SQL JOIN 이 낫다. 병합은 서로 다른 출처(쿼리 + REST 등)를 합칠 때 쓴다.
