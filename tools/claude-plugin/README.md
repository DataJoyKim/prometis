# Prometis Claude Code 플러그인

Claude Code 가 Prometis DSL 저장소에서 화면과 워크플로우를 만들도록 돕는 플러그인. 작업 절차(스킬)만 들어 있고, 규칙·예시·현재 정의는 Prometis 서버의 MCP(`/mcp`)에서 읽는다.

원본은 prometis 저장소의 `tools/claude-plugin/` 이고, 이 폴더의 **내용**을 공개 저장소 [DataJoyKim/prometis-claude-plugin](https://github.com/DataJoyKim/prometis-claude-plugin) 의 루트에 그대로 복사해 배포한다 (`.claude-plugin/marketplace.json` 이 저장소 루트에 있어야 한다). 서버 코드나 비밀값을 넣지 않는다.

## 설치

1. 콘솔 **Setting > AI 연결** 에서 토큰을 발급한다 (애플리케이션 관리자, 플랫폼 관리자가 베타를 허용한 애플리케이션만). 연결 명령도 그 화면에서 복사할 수 있다.
2. 터미널에서 DSL 저장소 폴더로 이동해 MCP 서버를 연결한다. `--scope project` 는 쓰지 않는다 (토큰이 `.mcp.json` 으로 저장소에 들어갈 수 있다).

```
cd <DSL 저장소 폴더>
claude mcp add --transport http prometis https://<host>/mcp --header "Authorization: Bearer <token>"
```

3. 같은 폴더에서 `claude` 를 실행하고, Claude Code 대화창에서 플러그인을 설치한다. 설치 후 안내가 나오면 Claude Code 를 다시 시작한다.

```
/plugin marketplace add DataJoyKim/prometis-claude-plugin
/plugin install prometis@prometis
```

4. 대화창에서 `/mcp` 를 입력해 `prometis` 가 connected 인지 확인한다.

토큰을 새로 발급했으면 터미널에서 `claude mcp remove prometis` 후 2번을 다시 한다.

## 구성

```
.claude-plugin/marketplace.json
plugins/prometis/.claude-plugin/plugin.json
plugins/prometis/skills/prometis-dsl/SKILL.md
```

스킬에는 서버 버전에 따라 바뀌는 규칙을 넣지 않는다 (MCP `get_guide`, `get_node_spec`, `get_view_component_spec` 이 원본). MCP 도구를 추가하거나 바꾸면 스킬 절차도 같이 고치고 `version` 을 올린 뒤 공개 저장소에 다시 복사한다.
