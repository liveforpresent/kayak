# kayak

사내 회의실 예약 시스템입니다.

- **구성원:** 장소 찾기, 신청할 수 있는 시간 확인, 예약 신청, 내 예약의 변경과 취소, 조기 반납
- **관리자:** 구성원의 기능과 승인, 거절
- **API로만 제공:** 관리자 취소와 조기 종료, 장소 설정, 점검 영향 예약, 이력

저장소에 있는 것은 다음과 같습니다.

- `api`: 백엔드 (Kotlin, Spring Boot, PostgreSQL)
- `web`: 화면 (정적 파일, nginx)
- 설계 문서: [요구사항](docs/REQUIREMENTS.md), [도메인 규칙](docs/DOMAIN_RULES.md), [아키텍처](api/docs/ARCHITECTURE.md), [결정 기록](docs/adr/)

바로 실행하려면 [실행](#실행)을, 주요 기능을 써 보려면 [5분 만에 둘러보기](#5분-만에-둘러보기)를 확인해 주세요.

## 문제 해결 기록

고른 이유, 측정 조건, 남은 한계는 각 문서에 있습니다.

| 문제 | 해결 | 결과 |
|---|---|---|
| [예약이 쌓일수록 조회와 신청이 느려짐](docs/troubleshooting/0001_BOOKING_TIME_RANGE_QUERY.md) | 인덱스 추가 없이 조회 조건 변경 | 예약 40만 건에서 신청할 때의 조회 2.7ms → 0.07ms |
| [본인 예약과 겹쳤는데 다른 사람에게 뺏긴 것처럼 보임](docs/troubleshooting/0002_BOOKING_OVERLAP_REASON.md) | 본인 예약을 먼저 검사하고 안내 문구 수정 | 누구의 예약과 겹쳤는지 구분해 알림 |
| [거절될 때마다 다른 시간을 추측해야 함](docs/troubleshooting/0003_AVAILABLE_TIMES.md) | 신청과 같은 규칙으로 가능한 시간을 모두 안내 | 시작 시각 48개에 실제로 신청한 결과와 일치 |

## 시스템 구성

### 전체 구성

```mermaid
flowchart LR
  browser[브라우저] -->|HTTP| web[web<br/>화면 제공, nginx]
  web -->|/api 요청| api[api<br/>Spring Boot]
  api --> db[(db<br/>PostgreSQL)]
```

- Docker Compose로 한 번에 실행합니다. api와 db의 포트는 밖으로 열지 않고 web으로만 접속합니다.
- 시작 순서와 비밀값, 장소 데이터까지 담은 도식은 [아키텍처 1장](api/docs/ARCHITECTURE.md#1-구성도)에 있습니다.

### 백엔드 내부 구조

예약, 장소, 구성원을 각각 모듈로 만들고, 모듈마다 안쪽을 헥사고날 구조(포트와 어댑터)로 나눴습니다.

#### 모듈 안쪽: 헥사고날 구조

예약 모듈을 기준으로 그렸습니다. 실선은 호출, 점선은 인터페이스 구현입니다.

```mermaid
flowchart LR
  subgraph inbound[들어오는 어댑터]
    web[컨트롤러<br/>adapter.web]
    scheduler[만료 스케줄러<br/>adapter.scheduler]
  end
  subgraph inside[안쪽: 규칙과 처리 순서]
    usecase[유스케이스<br/>application]
    domain{{예약 규칙<br/>domain}}
    port([저장소 포트<br/>application.port])
  end
  subgraph outbound[나가는 어댑터]
    persistence[저장소 구현<br/>adapter.persistence]
  end
  web --> usecase
  scheduler --> usecase
  usecase --> domain
  usecase --> port
  port ~~~ persistence
  persistence -.->|구현| port
  persistence --> db[(PostgreSQL)]
```

- **DB와 분리:** 유스케이스는 포트(인터페이스)만 알고, DB를 다루는 코드는 바깥의 어댑터가 포트에 맞춰 구현합니다.
- **규칙만 따로 테스트:** `domain`은 Spring과 DB를 참조하지 않습니다.
- **포트는 나가는 쪽에만:** 유스케이스는 구현이 하나뿐이라 인터페이스를 만들지 않고 컨트롤러가 직접 호출합니다.
- **자동 검사:** 바깥에서 안쪽으로만 의존하는지 [아키텍처 테스트](api/docs/TEST_PLAN.md#아키텍처-검사)로 확인합니다.

#### 모듈 사이: 의존 방향

화살표는 의존하는 방향입니다.

```mermaid
flowchart LR
  booking[예약<br/>booking] --> place[장소<br/>place]
  place --> member[구성원<br/>member]
  booking --> member
```

- 반대 방향으로 참조하면 컴파일되지 않습니다.
- 예약은 장소와 구성원의 `application`을 거쳐 잠금과 설정을 얻습니다. 다른 모듈의 포트와 어댑터는 쓰지 않습니다.
- **신청 한 건의 순서:** 동시 처리 한도 확인 → 예약자와 장소 잠금 → 규칙 검사 → 저장

공통 모듈까지 담은 구성은 [아키텍처 2장](api/docs/ARCHITECTURE.md#2-모듈과-패키지), 신청, 변경, 승인의 자세한 흐름은 [5장](api/docs/ARCHITECTURE.md#5-예약-흐름)에 있습니다.

## 핵심 설계 결정

비교한 대안과 감수할 단점은 각 문서에 있습니다.

| 결정 | 효과 | 기록 |
|---|---|---|
| 신청할 때 예약자와 장소를 차례로 잠그고, DB 제약으로 한 번 더 막음 | 동시에 신청해도 겹친 예약이 저장되지 않음 | [ADR 0003](docs/adr/0003_BOOKING_CONCURRENCY.md) |
| 장소를 잠그는 요청은 동시에 6개까지만 처리 | 한 장소가 14초 동안 막혀 신청 30건이 밀렸을 때, 상관없는 조회의 중앙값 3.3초 → 8~12ms | [ADR 0013](docs/adr/0013_LIMITED_CONCURRENCY.md) |
| 승인 대기의 만료를 조회하거나 신청하는 시점에 판단 | 정리 작업이 늦어도 시작 시각이 지난 승인 대기가 새 예약을 막지 않음 | [ADR 0004](docs/adr/0004_PENDING_EXPIRATION.md) |
| 예약, 장소, 구성원을 모듈로 나누고 의존 방향을 고정 | 반대 방향으로 참조하면 컴파일되지 않음 | [ADR 0002](docs/adr/0002_MODULE_STRUCTURE.md) |

## 준비물

- 실행: Docker와 Docker Compose. JDK는 필요 없습니다.
- `api` 테스트: JDK 25와 실행 중인 Docker
- `web` 테스트: Node.js 22.7 이상

처음 실행할 때는 이미지와 라이브러리를 내려받으므로 인터넷이 필요합니다.

## 실행

저장소 루트에서 실행합니다.

```
docker compose up -d --wait
```

끝나면 http://localhost:8080 에서 아래 [계정](#계정)으로 로그인합니다. DB와 계정의 비밀번호는 처음 실행할 때 자동으로 만들어집니다.

코드를 바꾼 뒤에는 이미지를 다시 만듭니다.

```
docker compose up -d --wait --build
```

실행되지 않으면 [자주 생기는 문제](#자주-생기는-문제)를 확인해 주세요.

## 계정

계정은 미리 만들어져 있고 비밀번호 하나를 함께 씁니다.

| 로그인 ID | 이름 | 역할 |
|---|---|---|
| `admin1` | 관리자1 | 관리자 |
| `admin2` | 관리자2 | 관리자 |
| `member1` | 구성원1 | 구성원 |
| `member2` | 구성원2 | 구성원 |

비밀번호는 실행 중에 다음 명령으로 확인합니다.

```
docker compose exec api cat secrets/account-password
```

로그인은 역할별 기능을 확인하기 위한 최소한의 구현입니다. 이유와 SSO로 바꿀 때 달라지는 범위는 [ADR 0005](docs/adr/0005_AUTHENTICATION.md#운영에서-예상하는-방식)에 있습니다.

## 5분 만에 둘러보기

`RM-102`는 관리자의 승인이 필요하고, `RM-101`은 신청하면 바로 확정됩니다.

1. `member1`로 로그인합니다. "장소 찾기"에서 `RM-102`의 "일정 보기와 신청"을 누르고 내일 10:00~11:00을 신청합니다. 승인 대기가 됩니다.
2. 로그아웃하고 `admin1`로 로그인합니다. "승인 대기"에서 승인합니다.
3. 다시 `member1`로 로그인합니다. "내 예약"에서 확정된 것을 보고 "변경"을 눌러 시각을 14:00~15:00으로 바꿉니다. 다시 승인받아야 한다는 안내가 나오고, 확인란을 켜야 저장됩니다.
4. "취소"를 누릅니다. 비운 시간은 다른 사람이 바로 예약할 수 있습니다.

## API 명세

로그인한 브라우저에서 http://localhost:8080/api/docs 를 열면 코드에서 만든 OpenAPI 명세(JSON)가 나옵니다. 로그인과 로그아웃을 포함한 전체 API와 오류 코드는 [유스케이스와 API](api/docs/USE_CASES.md#2-api)에 있습니다.

## 장소 데이터

장소는 `data/places.json`에 있고 api가 시작할 때 읽습니다. 새 장소를 추가하려면 파일을 고치고 api를 다시 시작합니다.

```
docker compose restart api
```

- 이미 저장된 장소는 파일을 고쳐도 바뀌지 않습니다.
- 값이 잘못된 장소는 제외됩니다. 이유는 `docker compose logs api`에서 확인합니다.

## 테스트

### api

`api` 폴더에서 실행합니다. DB 테스트는 Testcontainers로 PostgreSQL을 띄웁니다.

Linux, macOS:

```
sh gradlew test
```

Windows:

```
.\gradlew.bat test
```

`-PskipDbTests`를 붙이면 Docker 없이 DB가 필요 없는 테스트만 실행합니다.

### web

저장소 루트에서 실행합니다.

```
node --test "web/test/*.test.mjs"
```

## 자주 생기는 문제

- **8080 포트를 이미 쓰고 있음:** 저장소 루트에 `.env` 파일을 만들고 `WEB_PORT=9090`처럼 적은 뒤 다시 실행합니다. 주소는 http://localhost:9090 이 됩니다.
- **`secrets-init`이 실패함:** 비밀번호를 담은 `secrets` 볼륨만 지워진 경우입니다. 기존 DB에는 다시 접속할 수 없으므로 [초기화](#초기화)한 뒤 실행합니다. 자세한 이유는 `docker compose logs secrets-init`에서 확인합니다.

## 종료

데이터는 남습니다. 다시 실행하면 이어서 씁니다.

```
docker compose down
```

## 초기화

DB의 모든 데이터와 비밀번호를 지웁니다. 다음에 실행하면 계정의 비밀번호도 새로 만들어집니다. 되돌릴 수 없습니다.

```
docker compose down -v
```
