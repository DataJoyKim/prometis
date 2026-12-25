# Prometis Claude Code 플러그인

Claude Code 가 Prometis DSL 저장소에서 화면과 워크플로우를 만들도록 돕는 플러그인. 작업 절차(스킬)만 들어 있고, 규칙·예시·현재 정의는 Prometis 서버의 MCP(`/mcp`)에서 읽는다.
이 폴더는 고객 배포용 공개 저장소(`prometis-claude-plugin`)로 그대로 내보낸다. 서버 코드나 비밀값을 넣지 않는다.

## 설치

1. 콘솔 **Setting > AI 연결** 에서 토큰을 발급한다 (애플리케이션 관리자, 플랫폼 관리자가 베타를 허용한 애플리케이션만).
2. DSL 저장소 폴더에서:

```
/plugin marketplace add <org>/prometis-claude-plugin
/plugin install prometis@prometis
claude mcp add --transport http prometis https://<host>/mcp --header "Authorization: Bearer <token>"
```

## 구성

```
.claude-plugin/marketplace.json
plugins/prometis/.claude-plugin/plugin.json
plugins/prometis/skills/prometis-dsl/SKILL.md
```

스킬에는 서버 버전에 따라 바뀌는 규칙을 넣지 않는다 (MCP `get_guide`, `get_node_spec`, `get_view_component_spec` 이 원본).
