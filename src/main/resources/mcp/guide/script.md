# 스크립트 작성 (조건식, 메시지 프로세서, 코드)

서버의 GraalVM JavaScript 에서 외부 접근 없이 실행된다(Java 클래스, 파일, 네트워크 불가). 입력은 `params` 하나이고, 실행 시간 제한이 있다.

## 조건식 (CONDITION)

`params` = IN 메시지의 행 배열. 한 줄이면 그 값으로 판정하고, `return` 이 있으면 여러 줄 스크립트로 실행한다.

```js
params.length > 0 && params[0].status === 'OK'
```

참/거짓: 숫자 0, 빈 문자열, 빈 배열, null/undefined 는 거짓. 문자열 'false', 'N' 은 **참**이다.
빈 메시지면 `params[0].x` 는 오류가 되어 워크플로우가 멈춘다. 길이 확인을 앞에 둔다.

## 메시지 프로세서와 코드

스크립트는 함수 본문처럼 쓰고 `return` 한 값이 OUT 메시지가 된다.

| 메시지 유형 | params | return |
|---|---|---|
| IN SELECT | IN 메시지의 행 배열 | |
| IN ALL | `{메시지ID: 행 배열}` | |
| OUT SELECT | | 객체 배열(행) 또는 객체 하나(한 행) |
| OUT ALL | | `{메시지ID: 행 배열}` 객체 (아니면 노드 실패) |

```js
return params.map(function (row) {
    return { empId: row.emp_id, pay: Math.round(row.salary * 1.1) };
});
```

- 메시지 프로세서: `workflow/message/{processorName}/metadata.json`(`processorType`: `SCRIPT`) + `script.js`.
- 코드: `workflow/code/{codeName}/metadata.json` + `script.js`. 여러 노드·워크플로우가 이름으로 같이 쓴다. 공통 계산은 코드로 만든다.
