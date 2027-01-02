# 폼에 입력칸 넣기

입력칸은 `form` 바로 아래가 아니라 **`form` → `row` → 입력칸** 으로 넣는다. `row` 는 자동으로 생기지 않으므로 직접 적는다.
입력칸의 `size`(`col-6` 등)는 `row` 안에서만 너비로 쓰인다. 한 `row` 에 여러 칸을 두면 12칸을 넘을 때 다음 줄로 내려간다.

```json
{ "type": "form", "id": "form1", "dataProvider": "emp", "children": [
  { "type": "row", "id": "row2", "children": [
    { "type": "input", "id": "empName", "field": "emp_name", "size": "col-6", ... },
    { "type": "date-input", "id": "hireDate", "field": "hire_date", "size": "col-6", ... }
  ] }
] }
```

틀린 예: `"type": "form", "children": [ { "type": "input", ... } ]`
