# Low-Code 플랫폼 / Prometis
## Overview
``가치있는 일에 집중 할 수 있는 환경을 만듭니다.``

Prometis는 어드민, 백오피스, 업무 시스템을 구축하는 Low-code 플랫폼입니다.

개발자가 아니어도 웹 콘솔에서 엔티티, 화면, 워크플로우, 데이터 소스를 정의하면 런타임이 그 정의를 해석해 실제 CRUD/어드민 화면과 API를 제공합니다. 화면마다 컨트롤러와 쿼리를 손으로 짜지 않아도 됩니다.

## 효과
- **반복 개발 제거** — 표준 CRUD/어드민 화면을 코드 없이 콘솔에서 조립합니다.
- **기존 시스템 연동** — 외부 DB(MySQL/MariaDB/MSSQL/Oracle), REST 서버, 파일 스토리지를 등록해 그대로 관리 대상으로 씁니다.
- **업무 로직의 시각화** — 요청 처리 흐름을 워크플로우 캔버스에서 노드와 연결선으로 설계하고, 조건 분기·반복·오류 응답·다른 워크플로우 호출까지 화면에서 정의합니다.
- **실행 추적과 디버깅** — n8n처럼 실행마다 노드별 요청 파라미터·응답·실패 메시지를 남겨, 어느 노드에서 문제가 생겼는지 빌더에서 바로 확인합니다.
- **멀티 애플리케이션** — 하나의 플랫폼에서 여러 애플리케이션을 만들고, 애플리케이션별로 사용자·권한·회사·가입 정책을 따로 운영합니다.
- **메타데이터 버전 관리와 배포** — 애플리케이션 메타데이터를 JSON DSL로 내보내 GitHub 저장소에 커밋하고, 다른 환경(dev → prod)에 골라서 배포합니다.

## 주요 기능

| 영역 | 내용 |
|------|------|
| 콘솔 (설계) | `/{applicationId}/console` — 엔티티, 쿼리, 화면(View Builder / 파일 화면), 메뉴, 레이아웃, 공통코드, 이미지 관리. 첫 화면은 사용현황·활동 추이 대시보드 |
| 런타임 (서비스) | `/{applicationId}/pages/{objectCode}` — 콘솔에서 정의한 화면을 렌더링, 화면 단위 인증/권한 검사 |
| 워크플로우 | 화면이 호출하는 요청 처리 단위. 자유 배치 캔버스에서 노드를 연결해 설계합니다. 파일 업로드(multipart) 지원 (노드 종류는 아래 표) |
| 실행 로그 | 워크플로우 실행 로그(누가·언제·결과·소요시간), 노드 실행 로그(노드별 요청/응답/실패 메시지), 화면 접근 로그. 빌더 실행 패널과 콘솔 Log 화면에서 조회, 보관 기간이 지나면 자동 삭제 |
| REST API | 워크플로우를 `/{applicationId}/rest/**` REST 엔드포인트로 공개. 파라미터 스키마 검증, 응답 매핑, API 문서/테스트 호출 |
| 스케줄러 | Quartz 기반. cron 주기로 워크플로우 실행, 실행 이력 관리 |
| 데이터 소스 | 외부 DB, REST 서버, 파일 스토리지(LOCAL), 알림(SMTP) 연결 등록 |
| 플러그인 | pf4j 플러그인(jar)을 올려 워크플로우 `PLUGIN` 노드로 실행 (`plugin-api`, `plugin-template` 모듈 제공) |
| 보안 | JWT 쿠키 인증, 권한 코드 기반 인가(콘솔/화면/워크플로우), 워크플로우별 IP·도메인 접근 제어 |
| 가입/초대 | 이메일 인증코드 기반 공개 가입, 관리자 초대, 애플리케이션 가입 정책(초대 전용/승인/공개) |
| 배포 | 메타데이터 → JSON DSL 변환·검증 → GitHub 커밋 (Git Data API 사용), 저장소의 DSL을 미리보기 후 선택한 항목만 이 애플리케이션에 반영 |

### 워크플로우 노드

| 노드 | 하는 일 |
|------|---------|
| `ENTITY` | 콘솔에서 정의한 엔티티로 조회/등록/수정/삭제 |
| `SQL` | 등록한 쿼리를 외부 DB에 실행 |
| `REST_CLIENT` | 등록한 외부 REST 서버 호출 |
| `MESSAGE_PROCESSOR` | 등록한 JS 스크립트로 메시지 가공 |
| `CODE` | 등록한 JS 코드를 기능명으로 실행. 빌더의 코드 설정 팝업에서 작성·테스트하고 여러 노드에서 재사용 |
| `NOTIFICATION` | 알림(메일) 발송 |
| `FILE` | 파일 스토리지에 읽기/업로드/삭제 |
| `PLUGIN` | 업로드한 플러그인 실행 |
| `CONDITION` | JS 판정식으로 if / else if / else 분기 |
| `LOOP` | 메시지의 행마다 반복 흐름 실행 후 결과를 합침 |
| `WORKFLOW` | 같은 애플리케이션의 다른 워크플로우 호출 (순환 호출 차단) |
| `ERROR_MESSAGE` | 흐름을 멈추고 지정한 오류 응답 반환 |

노드끼리는 메시지 ID로 데이터를 주고받습니다. 노드마다 IN/OUT 메시지 유형(`NONE` / `SELECT` 한 메시지 / `ALL` 전체 메시지)을 정할 수 있고, 쓸 수 있는 유형은 노드 종류마다 정해져 있습니다. 스크립트(메시지 처리·코드·조건 판정식)는 GraalVM 샌드박스에서 실행되며 실행 시간 제한(`platform.script.timeout`)을 넘으면 그 노드는 실패합니다.

## Tool
- Java 17, Spring Boot 3.3.4 (Web, Data JPA, Validation, Mail, Quartz)
- Thymeleaf + AdminLTE, ag-Grid (별도 프론트엔드 빌드 없음)
- GraalVM Polyglot JS (워크플로우 스크립트 샌드박스 실행)
- pf4j (워크플로우 플러그인), CodeMirror, Chart.js
- MariaDB (메타데이터 DB) / H2 (로컬 개발)
- JWT (jjwt), jBCrypt

## 시작하기

### 로컬 개발 (H2)
`dev` 프로필은 임베디드 H2(`C:\admin-builder\data\admin-builder`)를 쓰고, 템플릿/정적 리소스를 소스 폴더에서 바로 읽습니다.

```bash
# Windows
gradlew.bat bootRun --args="--spring.profiles.active=dev"
# macOS / Linux
./gradlew bootRun --args="--spring.profiles.active=dev"
```

- 접속: http://localhost:8080
- H2 콘솔: http://localhost:8080/h2-console
- 최초 기동 시 플랫폼 관리자 계정이 생성됩니다 (`dev` 프로필 기준 `sysadmin` / `sysadmin1!`). `dev` 프로필에는 로컬 전용 JWT·배포 토큰 키가 들어 있고, 기본(운영) 프로필에는 키 기본값이 없어 아래 환경변수가 필요합니다.

### 기본 프로필 (MariaDB)
기본 설정은 MariaDB 메타데이터 DB(`app-builder-metadatadb:3306/metadatadb`)에 연결하며 아래 환경변수가 필요합니다.

| 환경변수 | 용도 |
|----------|------|
| `DB_USERNAME`, `DB_PASSWORD` | 메타데이터 DB 계정 |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | 가입 인증코드·초대 메일 발송 (`spring.mail.host`가 없으면 로그로 대체) |
| `JWT_SECRET_KEY` | 로그인 토큰(JWT) 서명 키. base64, 디코딩해서 32바이트 이상 (예: `openssl rand -base64 48`). **필수, 없으면 기동 실패.** 변경 시 전원 재로그인 |
| `DEPLOY_TOKEN_SECRET_KEY` | GitHub 토큰 암호화 키. **필수, 없으면 기동 실패.** 변경 시 저장된 토큰 재입력 필요 |
| `SYSADMIN_INITIAL_PASSWORD` | 플랫폼 관리자 계정이 아직 없을 때 만들 초기 비밀번호. 계정이 이미 있으면 쓰이지 않음 |
| `MCP_PUBLIC_BASE_URL` | 선택. AI 연결(MCP) `preview_view` 미리보기 링크 앞에 붙일 외부 주소 (예: `https://app.example.com`). 비우면 요청이 들어온 주소. 리버스 프록시 뒤에서 링크가 내부 주소로 나오면 설정 |

### 주요 설정 (`application.yml`의 `platform.*`)

| 설정 | 기본값 | 용도 |
|------|--------|------|
| `platform.workflow.max-execute-step` | 1000 | 실행 한 번에 거칠 수 있는 최대 노드 수 |
| `platform.workflow.max-call-depth` | 10 | 워크플로우 호출 최대 깊이 |
| `platform.workflow.max-loop-count` | 1000 | 반복 노드 하나의 최대 행 수 |
| `platform.script.timeout` | 10s | 스크립트 한 번의 최대 실행 시간 (0 이하 = 제한 없음) |
| `platform.log.retention-days` | 90 | 실행·노드·화면 접근 로그 보관 일수 (0 이하 = 삭제 안 함) |
| `platform.log.cleanup-cron` | `0 30 3 * * *` | 로그 정리 시각 (`-` = 자동 정리 끔) |
| `platform.log.node.enabled` | true | 노드 실행 로그 기록 여부. 요청/응답을 그대로 남기므로 개인정보가 들어갈 수 있습니다 |
| `platform.view.root-path`, `platform.plugin.root-path` | `/app/prometis` | 파일 화면 소스, 플러그인 jar를 두는 경로 |

### 빌드 / 테스트
```bash
./gradlew build
./gradlew test
./gradlew test --tests "com.prometis.appbuilder.app.workflow.WorkflowServiceTest"
# 플러그인 업로드용 jar
./gradlew :plugin-template:jar
```

## 프로젝트 구조

```
src/main/java/com/prometis
├── appbuilder
│   ├── app          # 런타임: workflow, node, code, entity, query, view, restapi, scheduler,
│   │                #         datasource, executor(sql/rest/script/file/notification), image, log ...
│   ├── console      # 콘솔(설계 화면) 컨트롤러와 REST API, deploy(DSL/GitHub)
│   ├── platform     # 홈, 애플리케이션 관리, 가입/초대, 사용자
│   └── security     # JWT 인증, 토큰, 보안 필터
└── core             # 공통 유틸: 암호화, 예외, util
src/main/resources
├── templates        # console / pages / template / login / home / error
└── static/core      # HttpClient.js, Grid.js, Popup.js, Util.js 등 공용 클라이언트 모듈
plugin-api           # 플러그인 개발용 API (호스트와 플러그인이 함께 씀)
plugin-template      # 플러그인 템플릿
docs                 # 기능 기획(PRD), 가이드 문서
```

## License

Apache License 2.0 — 자세한 내용은 [LICENSE](LICENSE) 파일을 참고하세요.
