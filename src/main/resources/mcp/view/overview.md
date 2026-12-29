# 화면빌더 컴포넌트

VIEW_BUILDER 화면의 `content` 는 컴포넌트 트리다. 각 컴포넌트는 `{ "type": 타입, ...옵션, "children": [ ... ] }` 이고, 옵션의 기본값은 타입별 `componentOptions()` 에 있다.

## 뼈대

맨 위에는 `row` 를 둔다(여러 개 가능). 그 안에 `col`/`card` 를 둔다.

```json
[ { "type": "row", "id": "row1", "children": [
    { "type": "card", "id": "card1", "size": "col-12", "title": "사원 목록", "useCardHeader": true, "children": [
      { "type": "button", "id": "button1", "label": "조회", "icon": "fas fa-search", "action": "search" },
      { "type": "card-body", "id": "card-body1", "children": [ ... ] }
    ] }
] } ]
```

- `layout` 은 `content` 에 넣지 않는다. 화면빌더가 편집할 때 자동으로 씌우는 바깥 틀이고 저장되지 않는다. 넣으면 실제 화면에서 그 안의 컴포넌트가 그려지지 않는다.
- `card` 의 children 에는 `button`/`custom-html`(헤더 오른쪽 도구 영역)과 `card-body`(본문)만 둔다.
- `size` 는 Bootstrap 그리드 클래스 (`col-12`, `col-6`, `col-auto`).
- `card`/`col`/입력 필드(`input`, `select` 등)의 `size` 는 PC(768px 이상) 크기다. 모바일 크기는 `mobileSize` 에 같은 형식으로 적는다. 생략하면 `col-12`(한 줄 전체), `size` 가 `col-auto` 면 `col-auto`. 모바일에서도 두 개씩 나란히 두려면 `"mobileSize": "col-6"`. 모바일에서는 `mobileSize` 가 `col-auto` 일 때만 입력 필드의 `width` 가 적용된다.
- `id` 는 화면 안에서 유일하게. 시트 `id` 는 전역 변수 이름이 되므로 영문·숫자만 (`empSheet`).

## 데이터 연결

- `sheet`: `dataProvider` = 메시지 ID. 워크플로우 결과를 `DATA_BINDING` 으로 그리고, 요청에 그 메시지 ID 를 넣으면 바뀐 행(`_status` C/U/D 포함)만 보낸다.
  `columns[]`: `{field, label, type(text/number/combo/check/date), width, align(left/center/right), hide, editable, required, codeName, useFirstItem, firstItemLabel, firstItemValue}`. `field` 는 메시지 필드명(쿼리 컬럼명)과 같아야 한다.
  `rowSelectAction` = 행을 고르면 실행할 액션 이름 (선택). 첫 번째 인자로 고른 행을 넘긴다. `columns` 에 있는 필드만 담기므로 키는 `hide: true` 컬럼으로라도 넣는다. 저장하지 않은 신규 행(`_status` C)을 고르거나 선택이 풀릴 때는 실행하지 않는다.
- 입력 컴포넌트(`input`/`date-input`/`textarea`/`select`/`radio`/`checkbox`/`toggle`)의 `field` = 감싸는 `form` 의 메시지(`dataProvider`)에서 연결할 컬럼명(영문자, 숫자, `_`). 메시지의 첫 행과 양방향으로 연결된다 (`get_guide(view)`). `field` 가 없거나 `form` 밖이면 연결되지 않고, 이때 값은 SCRIPT 액션에서 `$('#id').val()` 로 읽는다.
- `checkbox`/`toggle` 의 `checkedValue`/`uncheckedValue` = 켰을 때/껐을 때 데이터에 들어가는 값. `uncheckedValue` 를 생략하면 껐을 때 null 이다.
- 입력값 검증 (`field` 가 있고 `form` 안에 있는 칸만, WORKFLOW 액션이 그 폼을 보내기 전에 검사한다. `get_guide(view)`):
  - `required` = 필수 입력 (`toggle` 제외). 라벨에 `*` 가 자동으로 붙으므로 `label` 에 직접 적지 않는다. `checkbox` 는 켜져 있어야 통과한다.
  - `input` 의 `validType` = `number`/`email`/`pattern` (비우면 검사 안 함). `pattern` = `validType` 이 `pattern` 일 때의 정규식이고 값 전체와 비교한다. `invalidMessage` = 형식 오류 문구 (선택).
  - `date-input` 의 `validateFormat` = `true` 면 `format` 에 맞는 날짜인지 검사한다 (생략하면 검사 안 함). `directInput` 을 켤 때 함께 적는다. `minField` = 시작일의 `field`. 그 날짜보다 앞서면 오류이고, 같은 날은 통과한다.
- `select`/combo 컬럼의 `codeName` 은 화면 `codes[].target`.
- `button` 의 `action` = 화면 액션 이름.
- `button` 의 `variant` = 스타일. `default`(기본: 조회, 엑셀), `primary`(강조 먹색: 저장, 등록), `primary-blue`(강조 파란색), `secondary`(보조: 행 추가, 초기화), `danger`(위험: 삭제). 생략하면 `default`. 강조는 카드에 하나만, 한 화면에서는 먹색과 파란색 중 하나만 쓴다.
- `card` 의 `icon` = 제목 앞 아이콘, Font Awesome 5 클래스 (선택). `description` = 제목 아래 작은 설명 (선택). `useHeaderDivider` = 헤더 구분선 (생략하면 보임, `false` 면 없앰).

## 타입

`get_view_component_spec(type)` 으로 타입별 옵션 기본값, 컨테이너 규칙, 옵션 패널을 화면빌더 소스 그대로 본다. 액션(`WORKFLOW`, `SCRIPT`, `NEW_DATA`)도 같은 도구로 본다.
