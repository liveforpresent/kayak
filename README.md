# kayak

사내 회의실 예약 시스템. 지금은 로그인, 장소 탐색, 예약 신청, 내 예약 API까지 있고 나머지 예약 기능과 업무 화면은 아직 없다.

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

끝나면 http://localhost:8080 에서 api 상태가 "정상"인지 확인한다. DB와 계정의 비밀번호는 처음 실행할 때 자동으로 만들어진다.

코드를 바꾼 뒤에는 이미지를 다시 만든다.

```
docker compose up -d --wait --build
```

8080 포트를 이미 쓰고 있으면 저장소 루트에 `.env` 파일을 만들고 `WEB_PORT=9090`처럼 적는다.

## 계정

계정은 미리 만들어져 있고 비밀번호 하나를 함께 쓴다.

| 로그인 ID | 이름 | 역할 |
|---|---|---|
| `admin1` | 관리자1 | 관리자 |
| `admin2` | 관리자2 | 관리자 |
| `member1` | 구성원1 | 구성원 |
| `member2` | 구성원2 | 구성원 |

비밀번호는 실행 중에 다음 명령으로 확인한다.

```
docker compose exec api cat secrets/account-password
```

## 장소 데이터

장소는 `data/places.json`에 있고 api가 시작할 때 읽는다. 새 장소를 추가하려면 파일을 고치고 api를 다시 시작한다.

```
docker compose restart api
```

- 이미 저장된 장소는 파일을 고쳐도 바뀌지 않는다.
- 값이 잘못된 장소는 제외된다. 이유는 `docker compose logs api`에서 확인한다.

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

DB의 모든 데이터와 비밀번호를 지운다. 다음에 실행하면 계정의 비밀번호도 새로 만들어진다. 되돌릴 수 없다.

```
docker compose down -v
```
