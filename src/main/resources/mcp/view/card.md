# 카드에 내용 넣기

`card` 의 `children` 은 두 곳으로 나뉜다.

- `card-body` → 카드 본문. **화면에 보일 내용은 모두 이 안에 넣는다**: `form`, `sheet`, 차트, 본문용 `custom-html`. 입력칸은 `row` 를 만들어 그 안에 둔다.
- `button`, `custom-html` → 헤더 오른쪽의 버튼 영역. 조회, 저장 같은 버튼을 둔다.

`card-body` 는 자동으로 생기지 않으므로 직접 적는다.

```json
{ "type": "card", "id": "card1", "size": "col-12", "mobileSize": "col-12", "title": "사원 등록", "icon": "", "description": "",
  "useCardHeader": true, "useHeaderDivider": true,
  "children": [
    { "type": "button", "id": "button1", "label": "저장", "icon": "fas fa-save", "variant": "primary", "action": "save" },
    { "type": "card-body", "id": "card-body1", "children": [
      { "type": "form", "id": "form1", "dataProvider": "emp", "children": [
        { "type": "row", "id": "row2", "children": [ ...입력칸... ] }
      ] }
    ] }
  ] }
```

틀린 예 (폼이 버튼 영역으로 간다): `"children": [ { "type": "form", ... } ]`
