# NOTIFICATION (알림 발송)

`functionName` = 알림 이름 (`workflow/notification/{notificationName}.json`). IN 행마다 한 통 보낸다.

```json
{
  "kind": "Notification", "version": 1,
  "notificationName": "APPROVAL_MAIL",
  "displayName": "결재 요청 메일",
  "dataSourceName": "MAIL",
  "enableSend": true,
  "toAlias": "to_address",
  "subject": "[결재] #{title}",
  "content": "#{emp_name} 님이 결재를 요청했습니다."
}
```

- 받는 사람은 IN 행의 `toAlias` 필드(기본 `to_address`) 값.
- `subject`/`content` 의 `#{name}` 은 IN 행의 같은 이름 필드로 바뀐다.
- `dataSourceName` = 알림 공급자 데이터소스 (SMTP). `enableSend: false` 면 보내지 않는다.
