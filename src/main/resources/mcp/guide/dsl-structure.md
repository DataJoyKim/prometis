# DSL 저장소 구조

저장소 최상위에 애플리케이션 ID 폴더가 있고 그 아래에 종류별 폴더가 있다. 도구에 보내는 경로는 저장소 최상위 기준이다 (`{applicationId}/workflow/workflow/EMP_LIST.json`).

## 파일 규칙

- 모든 JSON 문서는 `kind`(종류)와 `version`(1)으로 시작하고, ID 필드 값이 파일명(또는 폴더명)과 같아야 한다.
- 폴더를 두는 종류(쿼리, 메시지 프로세서, 코드, 화면)는 `{ID}/metadata.json` 과 본문 파일을 둔다.
  - 쿼리: `workflow/query/{queryName}/metadata.json` + `query.sql` (둘 다 필수)
  - 메시지 프로세서: `workflow/message/{processorName}/metadata.json` + `script.js` (둘 다 필수)
  - 코드: `workflow/code/{codeName}/metadata.json` + `script.js` (둘 다 필수)
  - 화면: `view/view-object/{objectCode}/metadata.json`, 파일(FILE) 화면이면 `page.html`, 화면 액션은 `actions/{actionName}/metadata.json` (+ SCRIPT 액션이면 `script.js`)
- 나머지는 `{폴더}/{ID}.json` 한 파일이다. 사이트(레이아웃)는 `view/site/site.json` 하나.
- JSON 안의 문자열 컬럼에 들어가는 JSON(화면 content, 액션 contents, 스케줄러 requestMessage)은 문자열이 아니라 JSON 그대로 쓴다.
- 비밀번호와 시크릿은 DSL 에 없다. 회사, 이미지, 사용자, 사용자 그룹은 DSL 대상이 아니다.
- null 인 필드는 생략해도 되지만, 기존 파일을 고칠 때는 있는 필드를 지우지 않는다.

## 참조 관계 (validate_dsl 이 검사)

- 쿼리·엔티티 `dataSourceName` → 데이터베이스, REST 클라이언트 → REST 서버, 알림 → 알림 공급자
- 워크플로우 노드 `functionName` → SQL=쿼리, ENTITY=엔티티, REST_CLIENT=REST 클라이언트, NOTIFICATION=알림, MESSAGE_PROCESSOR=메시지 프로세서, CODE=코드, WORKFLOW=워크플로우
- REST API `workflowCode`, 스케줄러 `workflows[].workflowCode` → 워크플로우
- 메뉴 `objectCode` → 화면, `parentMenuCd` → 메뉴 / 사이트 `homeObjectCode` → 화면
- 화면 액션의 워크플로우(`contents.workflowCode`)와 화면 안의 버튼 `action` 은 검사하지 않는다. 직접 맞춘다.
