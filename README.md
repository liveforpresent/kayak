# kayak

사내 회의실 예약 시스템. 지금은 실행 환경만 있고 예약, 장소, 로그인 기능은 아직 없다.

- `api`: 백엔드 (Kotlin, Spring Boot, PostgreSQL)
- `web`: 화면 (정적 파일, nginx)
- 설계 문서: [요구사항](docs/REQUIREMENTS.md), [도메인 규칙](docs/DOMAIN_RULES.md), [아키텍처](api/docs/ARCHITECTURE.md), [결정 기록](docs/adr/)

## 준비물

- 실행: Docker와 Docker Compose. JDK는 필요 없다.
- 테스트: JDK 25와 실행 중인 Docker

처음 실행할 때는 이미지와 라이브러리를 내려받으므로 인터넷이 필요하다.

## 실행

저장소 루트에서 실행한다.

```
docker compose up -d --wait
```

끝나면 http://localhost:8080 에서 api 상태가 "정상"인지 확인한다. DB 비밀번호는 처음 실행할 때 자동으로 만들어진다.

코드를 바꾼 뒤에는 이미지를 다시 만든다.

```
docker compose up -d --wait --build
```

8080 포트를 이미 쓰고 있으면 저장소 루트에 `.env` 파일을 만들고 `WEB_PORT=9090`처럼 적는다.

## 테스트

`api` 폴더에서 실행한다. DB 테스트는 Testcontainers로 PostgreSQL을 띄운다.

Linux, macOS:

```
sh gradlew test
```

Windows:

```
.\gradlew.bat test
```

`-PskipDbTests`를 붙이면 Docker 없이 DB가 필요 없는 테스트만 실행한다.

## 종료

데이터는 남는다. 다시 실행하면 이어서 쓴다.

```
docker compose down
```

## 초기화

DB의 모든 데이터와 비밀번호를 지운다. 되돌릴 수 없다.

```
docker compose down -v
```
