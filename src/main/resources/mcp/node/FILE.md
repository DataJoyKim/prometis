# FILE (파일 읽기/올리기/지우기)

`functionName` = 파일 처리(파일 핸들러) 이름. **파일 핸들러는 DSL 대상이 아니다** — 배포 환경 콘솔에 같은 이름으로 등록되어 있어야 한다 (validate_dsl 이 WARNING 으로 알린다). 이름은 사용자에게 확인한다.

- 핸들러는 저장소(파일 저장소 데이터소스) + `filePath`(`#{param}` 표현식) + 동작(READ/UPLOAD/DELETE)으로 정의된다.
- 화면에서 `httpClient.postFiles(...)` 로 올린 파일이 있으면 파일마다 한 번 실행한다. IN 행이 하나면 모든 파일이 그 행을, 파일 수와 같으면 순서대로 짝지어 쓴다. 그 밖의 행 수는 실패.
- `#{original_filename}` 은 올린 파일 이름이다.
