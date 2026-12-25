# 스케줄러

cron 으로 워크플로우를 실행한다. 파일: `scheduler/{jobCode}.json`.

```json
{
  "kind": "SchedulerJob", "version": 1,
  "jobCode": "EHR_DAILY_CLOSE",
  "jobName": "일 마감",
  "cronExpression": "0 0 1 * * ?",
  "description": null,
  "enabled": true,
  "workflows": [
    { "workflowCode": "DAILY_CLOSE", "orderNum": 1, "requestMessage": { "closeParam": [ {} ] } }
  ]
}
```

- `jobCode` 는 **서버 전체에서** 유일하다. 애플리케이션 ID 를 접두어로 붙인다.
- `cronExpression`: Quartz 형식 6~7필드 (초 분 시 일 월 요일 [년]). 일과 요일 중 하나는 `?`.
- 스케줄러 실행에는 로그인 사용자가 없다. 실행할 워크플로우는 `useAuthValidation: false` 여야 한다.
- `requestMessage` 는 워크플로우 body(`{메시지ID: 행 배열}`) 그대로다.
