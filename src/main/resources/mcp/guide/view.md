# 화면

화면(View Object)은 `/{applicationId}/pages/{objectCode}` 주소로 열린다. 유형은 둘이다.

- `VIEW_BUILDER`: 컴포넌트 JSON(`content`)으로 그리는 화면. 콘솔 화면빌더로 이어서 고칠 수 있다. 조회/저장 같은 표준 업무 화면에 쓴다.
- `FILE`: HTML 소스(`page.html`)를 그대로 넣는 화면. 대시보드처럼 자유로운 화면에 쓴다.

## 화면 문서

`view/view-object/{objectCode}/metadata.json`

```json
{
  "kind": "ViewObject", "version": 1,
  "objectCode": "EMP_VIEW",
  "objectName": "사원 관리",
  "type": "VIEW_BUILDER",
  "useAuthValidation": true,
  "usePermissionValidation": false,
  "useToolbar": false,
  "content": [ ... 컴포넌트 ... ],
  "codes": [ { "name": "GRADE", "target": "GRADE", "type": "COMMON_CODE" } ]
}
```

- `objectCode`: 영문으로 시작, 영문·숫자·`_`·`-`. 만든 뒤 바꿀 수 없고, **유형(type)도 바꿀 수 없다**.
- `codes`: 화면이 쓸 코드 목록. `type` COMMON_CODE(공통코드 kind 코드) 또는 SQL(쿼리 이름, 결과의 code/name 컬럼). 화면에서는 `target` 이름으로 쓴다 (Select 의 `codeName`, 시트 combo 컬럼의 `codeName`).
- FILE 화면은 `content` 를 null 로 두고 같은 폴더에 `page.html` 을 둔다.

## VIEW_BUILDER content

`content` 는 컴포넌트 객체의 배열이고, 각 컴포넌트는 `{ "type": ..., 옵션..., "children": [...] }` 이다.
타입별 옵션은 `get_view_component_spec(type)` 이 화면빌더 소스에서 그대로 보여준다. **생략한 옵션에는 기본값이 들어가지 않으므로 옵션을 빠짐없이 적는다.** 구조나 필요한 옵션이 틀리면 검증에서 ERROR, 없는 옵션 이름과 빠진 배치 옵션은 WARNING 이 나온다. 새로 만든 화면은 WARNING 도 고친다. 모든 컴포넌트 `id` 는 화면 안에서 유일해야 한다.

데이터 연결은 `dataProvider` 로 한다. 시트(`sheet`)의 `dataProvider` 가 메시지 ID 다:
- 워크플로우 액션의 `requestMessages` 에 그 메시지 ID 를 넣으면 시트의 데이터(바뀐 행, `_status` 포함)를 보낸다.
- 결과 처리 `DATA_BINDING` 으로 응답 메시지를 그 시트에 그린다.

입력 컴포넌트(`input`, `select`, `date-input` 등)는 `form` 안에 넣고 `field` 에 컬럼명을 적으면 `form` 의 `dataProvider` 메시지 첫 행과 연결된다:
- `DATA_BINDING` 으로 받은 첫 행이 입력칸에 채워지고, 입력한 값은 `global._message.{메시지ID}[0]` 에 바로 들어간다. 워크플로우 액션의 `requestMessages` 에 그 메시지 ID 를 넣으면 입력한 값을 보낸다.
- SCRIPT 에서 값을 바꿀 때는 `$.observable(global._message.emp[0]).setProperty('emp_name', '홍길동')` 을 쓴다. 그냥 대입하면 입력칸이 바뀌지 않는다. 데이터를 통째로 바꿀 때는 `$('div[dataProvider="emp"]').trigger('bindData', [ rows ]);` 를 쓴다. `$('#id').val('값')` 으로 바꿨으면 `.trigger('input')` 을 붙인다.
- 손대지 않은 칸은 받은 값 그대로이고, 지운 칸은 null 이다. 검색 쿼리는 null 조건을 처리해야 한다(`#{keyword} IS NULL OR ...`).
- 데이터가 없는 폼(처음 열었을 때, 조회 결과가 없을 때)에는 컴포넌트의 기본값(`defaultValue`, `defaultChecked`, `useToday`, `select` 의 첫 항목)이 들어간다.
- `_status` 는 자동으로 정해진다: 데이터를 받으면(`DATA_BINDING`, `bindData`, `setData`) `U`, 데이터가 없는 폼과 `NEW_DATA` 로 비운 폼은 `C`. 데이터나 `columnSet` 에 `_status` 가 있으면 그 값을 쓴다. 삭제는 `columnSet` 에 `"{\"_status\":\"D\"}"` 를 적는다.
- 폼의 `dataProvider` 는 `image`, `metric`, 차트 등 다른 컴포넌트와 겹치지 않게 한다. 겹치면 폼에서 고친 값이 전송되지 않을 수 있다. 한 응답을 여러 곳에 그리려면 `DATA_BINDING` 을 `dataProvider` 마다 하나씩 둔다.
- 신규 입력: `NEW_DATA` 액션의 `messageId` 에 폼의 메시지 ID 를 적으면 입력칸이 기본값으로 돌아가고 `messageColumns` 의 값이 들어간다.
- 신규 저장이 끝나도 폼은 `C` 그대로다. 저장 결과 처리에서 다시 조회해 채우거나 `NEW_DATA` 로 비운다. 그러지 않으면 다시 저장할 때 또 등록된다.

입력값 검증은 입력 컴포넌트의 옵션(`required`, `validType`, `minField` 등)으로 적는다:
- WORKFLOW 액션이 확인창을 띄우기 전에 `requestMessages` 의 폼을 검사한다. 틀린 칸이 있으면 칸 아래에 오류를 보여주고, 요청을 보내지 않으며, 액션 결과는 `false` 다. 시트의 `required` 컬럼도 이때 검사해 토스트로 알린다.
- `columnSet` 의 `_status` 가 `D` 인 삭제와 숨긴 칸은 검사하지 않는다. 임시저장, 코드 중복 확인처럼 검사 없이 보낼 액션에는 `"skipValidation": "Y"` 를 적는다.
- 옵션으로 안 되는 규칙은 SCRIPT 액션에서 `if(!VB.utils.form.validate('emp')) return false;` 로 먼저 검사하고(인자는 폼의 메시지 ID), `VB.utils.form.showError('empCode', '이미 쓰는 코드입니다.');` 로 컴포넌트 `id` 의 칸에 오류를 보여준다.
- 화면 검증은 우회할 수 있다. 꼭 지켜야 하는 규칙은 워크플로우에서도 검사한다.

`form` 밖에 있거나 `field` 가 없는 입력칸은 메시지에 담기지 않는다. SCRIPT 액션에서 `$('#id').val()` 로 값을 읽어 메시지에 넣은 뒤 워크플로우 액션을 부른다 (예시 `list-search`. 입력한 값을 폼으로 저장하는 화면은 예시 `form-entry`).

## 액션

화면 폴더의 `actions/{actionName}/metadata.json`. 버튼의 `action` 에 actionName 을 적으면 누를 때 실행된다. 화면이 열릴 때 실행할 액션에는 `initOrder` 를 적는다.

```json
{
  "kind": "ViewAction", "version": 1,
  "actionName": "search",
  "displayName": "조회",
  "type": "WORKFLOW",
  "argsName": null,
  "contents": {
    "workflowCode": "EMP_LIST",
    "confirmMsg": "",
    "requestMessages": [ { "messageId": "searchParam", "columnSet": "" } ],
    "resultHandler": [ { "orderNum": "1", "handlerType": "DATA_BINDING", "handlerContent": "{\"messageId\":\"empList\",\"dataProvider\":\"empList\"}" } ],
    "failureHandler": [ { "orderNum": "1", "handlerType": "TOAST", "handlerContent": "" } ]
  }
}
```

- `type`: `WORKFLOW` 또는 `SCRIPT`. SCRIPT 는 `contents` 를 null 로 두고 같은 폴더에 `script.js` (함수 본문)를 둔다. `argsName` 은 쉼표로 구분한 인자 이름.
- `initOrder`: 화면이 열리면 자동으로 실행하는 순서(1 이상의 정수). 작은 번호부터 하나씩 끝난 뒤 다음으로 가고, 같은 번호는 함께 실행한다. 없으면 자동으로 실행하지 않는다. 앞 번호가 실패하면(워크플로우 실패, 스크립트 오류, 확인창 취소, `return false`) 다음 번호는 실행하지 않는다. 인자는 넘기지 않는다. 처음 조회는 custom-html 스크립트나 `setTimeout` 대신 이것을 쓴다.
- `requestMessages[].messageId`: 그 dataProvider 를 가진 시트나 폼이 있으면 그 데이터, 없으면 화면 전역 메시지 `global._message[messageId]`(없으면 `[{}]`)를 보낸다. `columnSet` 은 모든 행에 덮어쓸 값의 JSON 문자열(`"{\"use_yn\":\"Y\"}"`).
- WORKFLOW 액션의 `contents` 에는 `requestMessages`, `resultHandler`, `failureHandler` 를 모두 배열로 적는다. `failureHandler` 에는 적어도 `TOAST` 하나를 두어 실패를 알린다. 할 일이 없으면 `[]` 로 둔다.
- 결과/실패 처리 `handlerType`: `DATA_BINDING`(`{messageId, dataProvider}` → 응답 메시지를 그 시트/폼에), `TOAST`(`{message, type}` → 화면 오른쪽 아래에 잠깐 떴다 사라지는 알림), `ALERT`(`{message}` → 닫을 때까지 멈추는 브라우저 기본 창), `ACTION`(`{actionName}` → 다른 액션을 응답 `contents` 를 인자로 실행). `handlerContent` 는 JSON 을 담은 문자열이다.
- 결과 알림은 `TOAST` 를 쓴다. `message` 를 비우면 서버 메시지를 보여준다. `type` 은 `success`/`info`/`warning`/`error` 이고, 비우면 결과 처리는 `success`, 실패 처리는 `error` 다. 바로 뒤에 화면을 새로고침하거나 떠나면 토스트가 함께 사라지므로, 이때와 꼭 읽어야 하는 알림에만 `ALERT` 를 쓴다.
- `confirmMsg`: 실행 전에 확인창을 띄운다. 첫 줄은 제목, `\n` 뒤는 설명이다. `confirmText` 는 확인 버튼 문구(비우면 자동), `confirmType` 은 `danger`(빨간 버튼) 또는 `default` 이고, 비우면 "삭제", "초기화" 같은 말이 있을 때 위험 모양이 된다. 취소하면 실행하지 않고 액션 결과는 `false` 다.
- SCRIPT 액션에서도 `App.toast.success('저장했습니다')`(`info`/`warning`/`error`)와 `App.confirm('삭제할까요?')`(Promise, 확인 `true`)를 쓴다. 스크립트는 `async` 가 아니므로 `return App.confirm('...').then(ok => ok ? VB.doAction('remove') : false);` 처럼 쓴다. `alert()`, `confirm()` 은 쓰지 않는다.
- SCRIPT 액션 안에서: `global._message[id] = [ {...} ]` 로 메시지를 넣고, `VB.doAction('액션명', 인자)` 로 다른 액션을 부르고, jQuery(`$('#id').val()`)를 쓸 수 있다.
- `VB.doAction` 은 WORKFLOW 액션이면 끝날 때 완료되는 Promise(성공 `true`, 실패 `false`)를 돌려준다. 결과 처리의 `ACTION` 으로 이어진 액션까지 기다린다. SCRIPT 액션은 스크립트가 `return` 한 값을 돌려주므로, 안에서 부른 액션이 끝나기를 기다리게 하려면 `return VB.doAction('액션명');` 으로 쓴다.
- 시트의 `rowSelectAction` 처럼 인자를 받는 SCRIPT 액션은 `argsName` 에 이름을 적는다. WORKFLOW 액션은 인자를 요청에 담지 않으므로, 고른 행으로 상세를 조회하려면 SCRIPT 액션(`argsName: "row"`)에서 `global._message.detailParam = [row]; return VB.doAction('loadDetail');` 처럼 메시지에 넣고 부른다.

## FILE 화면 (page.html)

`<body>` 안에 그대로 들어간다(템플릿 해석 없음). jQuery, Bootstrap, AdminLTE, `HttpClient` 가 이미 로드되어 있다. 워크플로우는 이렇게 부른다:

```js
const httpClient = new HttpClient();
httpClient.post('/' + APPLICATION_ID + '/workflow', null, {
    header: { workflowCode: 'EMP_LIST', objectCode: 'EMP_DASHBOARD' },
    body:   { searchParam: [ {} ] }
}, function (response) {
    const rows = response.contents.empList || [];
}, function (error) { });
```

파일 업로드는 `httpClient.postFiles(url, requestMessage, files, success, error)` (워크플로우의 FILE 노드가 받는다).
