# 입력 폼 저장 화면

왼쪽 카드의 폼에 입력한 한 건을 검사해 저장하고, 오른쪽 카드에 안내를 보여주는 화면.

## 구성

| 파일 | 역할 |
|---|---|
| `view/view-object/LEAVE_FORM/` | 화면: 카드 2개, 폼(입력칸 5개), 액션 2개 |
| `workflow/workflow/LEAVE_SAVE.json` | 저장: `leave`(폼의 한 건) → ENTITY → `leaveSaved` |
| `workflow/entity/LEAVE_REQUEST.json` | 저장용 엔티티. `leave_id` 는 DB 가 채우는 키라 등록할 때 쿼리에서 뺀다 (`EXCLUDE_QUERY`) |
| `setting/common-code/LEAVE_TYPE.json` | 휴가 종류 |

## 흐름

1. 화면을 열면 폼에 처음 값이 들어간다 (시작일은 오늘, `_status` 는 `C`).
2. 신청 버튼 → WORKFLOW 액션 `save` 가 필수값과 형식을 검사하고 확인을 받은 뒤 `leave` 를 `LEAVE_SAVE` 에 보낸다.
3. 저장되면 알림을 띄우고 `reset`(NEW_DATA)으로 폼을 비운다. 비우지 않으면 다시 누를 때 또 등록된다.

## 눈여겨볼 것

- `card` → `card-body` → `form` → `row` → 입력칸 순서로 넣는다. 카드 바로 아래에는 `card-body` 와 헤더 버튼만 있다.
- 본문에 보일 `custom-html` 도 `card-body` 안에 있고, 내용은 `htmlContent` 에 적는다.
- 생략한 옵션에는 기본값이 들어가지 않으므로 옵션을 모두 적었다.

## 바꿀 것

- `MAIN_DB` → `list_datasources` 의 데이터베이스 이름. 테이블·컬럼은 `get_table_schema` 결과로.
- 이 예시의 `datasource/` 파일은 검증용 자리표시자다. 실제 저장소에는 보내지 않는다.
