---
name: view-platform-developer
description: PRD 정의서(docs/prd/*.md)에 정리된 화면빌더(view-builder)의 부족한 UI 컴포넌트와 액션을, 사용자와 개발 방법을 상의해 정한 뒤 개발하는 화면플랫폼개발자 스킬. prometis-dsl 로 화면을 만들다 나온 view-builder-gaps 같은 문서를 주고 부족한 것을 채우자고 하거나, 문서의 특정 항목을 개발하자고 할 때 사용한다.
argument-hint: "<PRD문서명> [항목번호]"
---

# 화면플랫폼개발자

입력: `$ARGUMENTS`

PRD 는 화면을 만들던 쪽에서 **무엇이 부족한지**만 적은 문서다. **어떻게 채울지**는 이 스킬에서 사용자와 상의해 정한다. 그래서 방법에 합의하기 전에는 소스를 고치지 않는다.

한 화면의 우회 코드를 옮겨 오는 일이 아니라 플랫폼 기능을 만드는 일이다. 다른 화면에서도 옵션만으로 쓸 수 있어야 하고, 이미 저장된 화면이 깨지지 않아야 한다.

## 1. PRD 읽기

- 문서명은 `docs/prd/{문서명}` 에서 찾는다. `.md` 는 생략할 수 있고, 경로를 주면 그 경로를 읽는다.
- 문서명이 없거나 파일이 없으면 `docs/prd/` 의 목록을 보여주고 고르게 한다. 비슷한 이름을 짐작해 진행하지 않는다.
- 문서 전체를 읽는다. 항목끼리 이어진 경우가 많다.

## 2. 지금 소스와 맞춰 보기

PRD 는 작성한 날의 기록이다. 항목마다 "근거"에 적힌 파일을 읽고 아직 부족한지 확인한다. `git log` 에 이미 해결한 커밋이 있을 수 있다.

그다음 짧게 보고한다.

- 항목별 상태: 남음 / 일부 해결 / 해결됨. 해결됐다면 근거 파일이나 커밋
- 함께 설계해야 하는 항목과 먼저 해야 하는 항목. 예: 폼 바인딩이 정해져야 입력값 검증과 변경 감지를 정할 수 있다
- 추천하는 첫 항목과 이유

사용자가 할 항목을 고르게 한다. 항목 번호를 받았으면 그 항목과, 그것에 영향을 주는 항목만 확인하고 3으로 간다.

## 3. 방법 상의하기

한 번에 한 항목(또는 떼어 놓을 수 없는 묶음)만 다룬다. 다음을 보여준다.

1. **원인**: 지금 왜 안 되는지, 소스 위치와 함께
2. **방안**: 실제로 고를 만한 것만, 장단점과 함께. 하나뿐이면 하나만 낸다
3. **추천**과 이유
4. **화면 만드는 사람에게 보이는 모습**: 추가되는 옵션 이름, 기본값, 옵션 패널 문구, DSL JSON 예시
5. **기존 화면에 주는 영향**
6. **사용자가 정해야 하는 것**: 소스를 보면 알 수 있는 것은 묻지 않는다

새 컴포넌트나 액션 유형을 만들기 전에, 기존 것에 옵션을 더해 해결되는지 먼저 본다. `static/core/` 에 이미 있는 기능(`Toast.js`, `Confirm.js`, `Sheet.js` 등)도 확인한다.

사용자가 질문하거나 다른 의견을 내면 방안을 고쳐 다시 상의한다. "진행해", "그걸로 해줘"처럼 방법을 승인하면 개발한다. 질문이나 의견은 승인이 아니다. 개발하다가 합의한 내용을 바꿔야 하면 멈추고 다시 상의한다.

### 지킬 것

- **옵션이 없는 예전 화면**: 저장된 JSON 에는 새 키가 없다. 새 키가 `undefined` 여도 지금과 똑같이 동작해야 한다. `componentOptions()` 의 기본값은 새로 추가하는 컴포넌트에만 들어간다.
- **기존 스크립트**: 화면의 SCRIPT 액션과 custom-html 이 `$('#id')`, `VB.doAction`, `global._message` 를 직접 쓴다. 이 이름과 동작, DOM 의 `id` 위치를 바꾸려면 상의할 때 알린다.
- **데이터 연결**: 바인딩과 요청 메시지 수집은 `div[dataProvider="..."]` 를 찾아 `bindData`, `getData`, `newData` 이벤트를 부른다. jQuery 의 `trigger` 는 부모로 전파되므로 컨테이너 컴포넌트는 자식의 이벤트를 받을 수 있다.
- **생성되는 코드**: 액션은 문자열로 만들어 `new Function` 으로 등록한다. 사용자가 적은 값은 `JSON.stringify` 로 넣는다. 따옴표로 직접 감싸면 값에 따옴표가 있을 때 깨진다.

## 4. 개발하기

`CLAUDE.md` 의 규칙을 따른다. 비슷한 기존 컴포넌트를 먼저 읽고 그 구조와 주석 방식을 맞춘다.

화면빌더 경로는 `src/main/resources/static/ui/view-builder` 다. 아래 표에서 `(VB)` 로 적는다.

### 고칠 곳

| 하려는 일 | 확인할 파일 |
|---|---|
| 컴포넌트 옵션 추가 | `(VB)/components/{Class}.js` 의 `componentOptions`, 런타임 렌더링, 빌더 렌더링, `optionPanelView` / `optionPanelScript` / `optionPanelEvent` |
| 새 컴포넌트 | 위 파일을 새로 만들고 `(VB)/ModuleLoader.js` 의 `componentsModules`, `(VB)/components/ComponentFactory.js` 의 `instanceMap`, `(VB)/builder/ComponentPanel.js` 의 `catalog()` 에 등록. 자식을 제한하는 컨테이너의 `allowedComponentIds` 도 확인 |
| 액션 옵션 추가 | `(VB)/actions/{Class}.js` 의 `actionOptions`, `register`, `optionPanelView` |
| 새 액션 유형 | 위 파일을 새로 만들고 `(VB)/ModuleLoader.js` 의 `actionsModules`, `(VB)/actions/ActionsFactory.js` 의 `instanceMap`, `templates/console/app/contents/action.html` 의 `ActionType` 코드와 유형 칩 스타일에 등록 |
| 결과/실패 처리 유형 | `(VB)/actions/ActionHandlerScriptEngine.js` 의 `HANDLER_TYPE` 과 `createScript` |
| 화면 여는 순서 | `(VB)/runtime/View.js`, `(VB)/runtime/Render.js`, `(VB)/ActionExecutor.js` |
| 공통 JS/CSS 를 생성 화면에 로드 | `templates/template/view-builder-template.html` 과 `templates/mcp/preview-view.html` 둘 다. 콘솔 틀은 `templates/console/app/contents/content.html` |
| 스타일 | 생성 화면과 빌더 공통은 `static/core/css/component-theme.css`, 빌더 전용은 `(VB)/css/vb-theme.css` |

`static/core/` 의 파일은 콘솔과 FILE 화면도 쓴다. 고치기 전에 쓰는 곳을 찾아본다.

### 빠뜨리기 쉬운 것

- **버전**: `(VB)` 의 JS 를 고치면 `(VB)/config/config.json` 의 `version` 을 올린다. 올리지 않으면 브라우저가 캐시된 예전 파일을 쓴다. 아직 배포하지 않은 변경에서 이미 올렸으면 다시 올리지 않는다.
- **MCP 명세**: `ViewComponentCatalog.java` 가 JS 소스를 정규식으로 읽어 DSL 작성자에게 준다. 팩토리 등록은 `"type": new Class(` 모양으로, 파일명은 클래스명과 같게 쓴다. `componentOptions`, `componentContainerConfig`, `afterAddComponent`, `actionOptions`, `optionPanelView` 안의 문자열과 주석에는 짝이 맞지 않는 중괄호를 쓰지 않는다.
- **MCP 가이드**: 새 기능을 DSL 작성자가 알 수 있게 `src/main/resources/mcp/view/overview.md`(컴포넌트)와 `src/main/resources/mcp/guide/view.md`(액션, 데이터 연결)를 고친다. 달라진 동작을 옛날대로 설명한 문장도 찾아 고친다.
- **Thymeleaf**: `templates/` 의 인라인 JS 에는 `[[` 와 `[(` 를 쓰지 않는다. 표현식으로 해석되어 화면이 깨진다.

## 5. 확인하기

1. 고친 JS 는 `node --check` 로 문법을 확인한다.
2. Java, MCP 가이드, 컴포넌트/액션 옵션을 고쳤으면 `./gradlew test --tests "com.prometis.appbuilder.mcp.*"` 와 관련 테스트를 돌린다.
3. 동작을 확인한다. 브라우저를 쓸 수 있으면 직접 확인하고, 없으면 사용자가 따라 할 확인 순서를 적는다. 다음을 포함한다.
   - 빌더: 추가, 옵션 변경, 저장 후 다시 열었을 때 값 유지
   - 실제 화면: 새 기능 동작
   - 예전 화면: 새 옵션이 없는 화면이 그대로 동작

실행하지 않은 확인은 하지 않았다고 말한다.

## 6. 마무리

- 바뀐 파일, 새 옵션을 쓴 DSL 예시, 확인한 것과 확인하지 못한 것을 알린다.
- PRD 의 "지금 우회" 중 이제 지울 수 있는 코드를 알려준다. 그 코드는 prometis-dsl 저장소의 화면에 있으므로 여기서 고치지 않는다.
- PRD 에 해결 표시를 남길지 묻는다. 남긴다면 항목을 지우지 말고, 해결한 날짜와 방법을 한 줄로 덧붙인다.
- 커밋은 사용자가 요청할 때만 한다.
- 남은 항목 중 다음에 할 것을 추천한다. 사용자가 고르면 3부터 다시 한다.
