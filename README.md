# kayak

사내 회의실 예약 시스템입니다.

- **구성원:** 장소 찾기, 신청할 수 있는 시간 확인, 예약 신청, 내 예약의 변경과 취소, 조기 반납
- **관리자:** 구성원의 모든 기능, 예약 승인과 거절
- **화면 없이 API로만 제공:** 관리자 취소와 조기 종료, 장소 설정, 점검 영향 예약, 이력

저장소는 다음과 같이 구성되어 있습니다.

- `api`: 백엔드 (Kotlin, Spring Boot, PostgreSQL)
- `web`: 화면 (정적 파일, nginx)
- 설계 문서: [요구사항](docs/REQUIREMENTS.md), [도메인 규칙](docs/DOMAIN_RULES.md), [아키텍처](api/docs/ARCHITECTURE.md), [결정 기록](docs/adr/)

## 목차

- **프로젝트 소개:** [서비스 범위와 조건](#서비스-범위와-조건), [문제 해결 기록](#문제-해결-기록), [시스템 구성](#시스템-구성), [핵심 설계 결정](#핵심-설계-결정)
- **실행 방법:** [준비물](#준비물), [실행](#실행), [계정](#계정), [5분 만에 둘러보기](#5분-만에-둘러보기)
- **참고:** [API 명세](#api-명세), [장소 데이터](#장소-데이터), [테스트](#테스트)
- **문제 해결과 종료:** [자주 생기는 문제](#자주-생기는-문제), [종료](#종료), [초기화](#초기화)

## 서비스 범위와 조건

### 예상 규모

임직원 약 1,800~2,000명이 쓰는 사내 서비스로 가정했습니다. 실제 운영 데이터가 아니라 설계와 테스트의 기준으로 정한 값입니다.

| 항목 | 예상 | 근거 |
|---|---|---|
| 회의실 | 90~150개 | 약 20명당 1개. 150개는 사용자가 약 3,000명으로 늘어날 때 |
| 하루 예약 | 450~1,200건 | 회의실당 5~8건 |
| 1년 예약 | 약 11만~29만 건 | 연간 근무일 245일 |
| 트래픽 | 평균 1 RPS, 피크 10~20 RPS | 하루 1,100명이 2번씩 방문하고, 방문마다 15건 요청 |

- **트래픽이 몰리는 시간:** 30일 뒤 날짜의 예약이 열리는 자정, 출근 직후, 매시 정각으로 예상했습니다.
- **성능 측정:** 이 문서의 응답 시간은 장소 100개, 예약 약 40만 건을 넣고 측정했습니다.

### 조건

- **실행 환경:** 외부 서비스 없이 Docker Compose만으로 실행하며, api는 단일 인스턴스입니다.
- **예약 규칙:** 30분 단위로 30일 후까지, 승인이 필요한 장소는 90일 후까지 예약합니다. 한 사람이 같은 시간에 두 곳을 예약할 수 없습니다. 전체 규칙은 [도메인 규칙](docs/DOMAIN_RULES.md)에 있습니다.
- **제외한 기능:** 반복 예약, 알림, 체크인, 외부 캘린더와 사내 계정 연동 등입니다. 이유는 [제외 범위](docs/REQUIREMENTS.md#제외-범위)에 있습니다.
- **초기 데이터:** 처음 실행하면 장소 5개와 계정 4개가 자동으로 등록됩니다.

## 문제 해결 기록

해결 방법을 선택한 이유, 측정 조건, 남은 한계는 각 문서에 있습니다.

| 문제 | 해결 | 결과 |
|---|---|---|
| [예약이 쌓일수록 조회와 신청이 느려짐](docs/troubleshooting/0001_BOOKING_TIME_RANGE_QUERY.md) | 인덱스를 추가하지 않고 조회 조건만 변경 | 예약 40만 건 기준, 신청할 때 실행하는 조회 2.7ms → 0.07ms |
| [본인 예약과 겹쳤는데 다른 사람이 먼저 예약한 것처럼 안내함](docs/troubleshooting/0002_BOOKING_OVERLAP_REASON.md) | 본인 예약을 먼저 검사하고 안내 문구 수정 | 본인 예약과 겹친 경우를 구분해서 안내 |
| [신청이 거절되면 가능한 시간을 직접 찾아야 함](docs/troubleshooting/0003_AVAILABLE_TIMES.md) | 신청과 같은 규칙으로 계산한 가능한 시간을 모두 표시 | 시작 시각 48개에 실제로 신청해 본 결과와 모두 일치 |

## 시스템 구성

### 전체 구성

```mermaid
flowchart LR
  browser[브라우저] -->|HTTP| web[web<br/>nginx, 정적 파일]
  web -->|/api 요청| api[api<br/>Spring Boot]
  api --> db[(db<br/>PostgreSQL)]
```

- Docker Compose로 한 번에 실행합니다. api와 db의 포트는 외부에 노출하지 않고 web을 통해서만 접속합니다.
- 시작 순서와 비밀값, 장소 데이터까지 포함한 다이어그램은 [아키텍처 1장](api/docs/ARCHITECTURE.md#1-구성도)에 있습니다.

### 백엔드 아키텍처

도메인별(예약, 장소, 구성원)로 모듈을 나누고, 각 모듈에 헥사고날 아키텍처(Ports and Adapters)를 적용했습니다.

#### 헥사고날 아키텍처

예약 모듈의 구조입니다. 실선은 호출, 점선은 인터페이스 구현입니다.

```mermaid
flowchart LR
  subgraph inbound[Inbound Adapter]
    web[컨트롤러<br/>adapter.web]
    scheduler[만료 스케줄러<br/>adapter.scheduler]
  end
  subgraph core[Application Core]
    usecase[유스케이스<br/>application]
    domain{{예약 규칙<br/>domain}}
    port([Repository 포트<br/>application.port])
  end
  subgraph outbound[Outbound Adapter]
    persistence[Repository 구현<br/>adapter.persistence]
  end
  web --> usecase
  scheduler --> usecase
  usecase --> domain
  usecase --> port
  port ~~~ persistence
  persistence -.->|구현| port
  persistence --> db[(PostgreSQL)]
```

- **DB와 분리:** 유스케이스는 포트(인터페이스)에만 의존하고, DB 접근 코드는 outbound adapter가 포트를 구현해 제공합니다.
- **도메인 단위 테스트:** `domain`은 Spring과 DB에 의존하지 않아 예약 규칙만 따로 테스트할 수 있습니다.
- **Outbound port만 사용:** 유스케이스는 구현이 하나뿐이라 inbound port를 따로 두지 않고 컨트롤러가 직접 호출합니다.
- **의존 방향 검증:** 의존이 adapter → application → domain 방향으로만 흐르는지 [아키텍처 테스트](api/docs/TEST_PLAN.md#아키텍처-검사)로 확인합니다.

#### 모듈 간 의존 관계

화살표는 의존 방향입니다.

```mermaid
flowchart LR
  booking[예약<br/>booking] --> place[장소<br/>place]
  place --> member[구성원<br/>member]
  booking --> member
```

- 반대 방향으로 참조하면 컴파일되지 않습니다.
- 예약 모듈은 장소와 구성원 모듈의 `application`을 통해서만 잠금을 걸고 설정을 조회합니다. 다른 모듈의 포트와 어댑터는 직접 사용하지 않습니다.
- **예약 신청의 처리 순서:** 동시 처리 한도 확인 → 예약자와 장소 잠금 → 규칙 검사 → 저장

공통 모듈까지 포함한 구성은 [아키텍처 2장](api/docs/ARCHITECTURE.md#2-모듈과-패키지), 신청, 변경, 승인의 자세한 흐름은 [5장](api/docs/ARCHITECTURE.md#5-예약-흐름)에 있습니다.

## 핵심 설계 결정

검토한 대안과 트레이드오프는 각 문서에 있습니다.

| 결정 | 효과 | 기록 |
|---|---|---|
| 신청할 때 예약자와 장소를 차례로 잠그고, DB 제약 조건으로 한 번 더 방지 | 동시에 신청해도 겹치는 예약이 저장되지 않음 | [ADR 0003](docs/adr/0003_BOOKING_CONCURRENCY.md) |
| 장소를 잠그는 요청은 동시에 6개까지만 처리 | 한 장소가 14초 동안 잠겨 신청 30건이 밀렸을 때, 관련 없는 조회의 응답 시간 중앙값 3.3초 → 8~12ms | [ADR 0013](docs/adr/0013_LIMITED_CONCURRENCY.md) |
| 승인 대기 예약의 만료 여부를 조회나 신청 시점에 판단 | 만료 스케줄러가 늦게 실행되어도 시작 시각이 지난 승인 대기 예약이 새 예약을 막지 않음 | [ADR 0004](docs/adr/0004_PENDING_EXPIRATION.md) |
| 예약, 장소, 구성원을 모듈로 나누고 의존 방향을 고정 | 반대 방향으로 참조하면 컴파일되지 않음 | [ADR 0002](docs/adr/0002_MODULE_STRUCTURE.md) |

## 준비물

- 실행: Docker와 Docker Compose. JDK는 필요 없습니다.
- `api` 테스트: JDK 25와 실행 중인 Docker
- `web` 테스트: Node.js 22.7 이상

처음 실행할 때는 이미지와 라이브러리를 다운로드하므로 인터넷 연결이 필요합니다.

## 실행

저장소 루트에서 실행합니다.

```
docker compose up -d --wait
```

실행이 완료되면 http://localhost:8080 에서 아래 [계정](#계정)으로 로그인합니다. DB와 계정의 비밀번호는 처음 실행할 때 자동으로 생성됩니다.

코드를 수정한 뒤에는 이미지를 다시 빌드합니다.

```
docker compose up -d --wait --build
```

실행되지 않으면 [자주 생기는 문제](#자주-생기는-문제)를 확인해 주세요.

## 계정

테스트용 계정 4개가 미리 등록되어 있으며, 비밀번호는 모두 같습니다.

| 로그인 ID | 이름 | 역할 |
|---|---|---|
| `admin1` | 관리자1 | 관리자 |
| `admin2` | 관리자2 | 관리자 |
| `member1` | 구성원1 | 구성원 |
| `member2` | 구성원2 | 구성원 |

비밀번호는 서비스가 실행 중일 때 다음 명령으로 확인합니다.

```
docker compose exec api cat secrets/account-password
```

로그인은 역할별 기능을 확인하기 위한 최소한의 구현입니다. 이유와 SSO로 바꿀 때 달라지는 범위는 [ADR 0005](docs/adr/0005_AUTHENTICATION.md#운영에서-예상하는-방식)에 있습니다.

## 5분 만에 둘러보기

`RM-102`는 관리자의 승인이 필요하고, `RM-101`은 신청하면 바로 확정됩니다.

1. `member1`로 로그인합니다. "장소 찾기"에서 `RM-102`의 "일정 보기와 신청"을 누르고 내일 10:00~11:00을 신청합니다. 예약이 승인 대기 상태가 됩니다.
2. 로그아웃하고 `admin1`로 로그인합니다. "승인 대기"에서 예약을 승인합니다.
3. 다시 `member1`로 로그인합니다. "내 예약"에서 예약이 확정된 것을 확인하고 "변경"을 눌러 시각을 14:00~15:00으로 바꿉니다. 다시 승인받아야 한다는 안내가 나오고, 확인란을 체크해야 저장됩니다.
4. "취소"를 누릅니다. 취소한 시간은 다른 사람이 바로 예약할 수 있습니다.

## API 명세

로그인한 브라우저에서 http://localhost:8080/api/docs 를 열면 코드에서 자동 생성한 OpenAPI 명세(JSON)를 볼 수 있습니다. 로그인과 로그아웃을 포함한 전체 API와 오류 코드는 [유스케이스와 API](api/docs/USE_CASES.md#2-api)에 있습니다.

## 장소 데이터

장소는 `data/places.json`에 있고 api가 시작할 때 읽습니다. 새 장소를 추가하려면 파일을 수정하고 api를 재시작합니다.

```
docker compose restart api
```

- 이미 등록된 장소는 파일을 수정해도 바뀌지 않습니다.
- 값이 잘못된 장소는 등록되지 않습니다. 이유는 `docker compose logs api`에서 확인합니다.

## 테스트

### api

`api` 폴더에서 실행합니다. DB 테스트는 Testcontainers로 PostgreSQL을 실행합니다.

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

- **8080 포트가 이미 사용 중임:** 저장소 루트에 `.env` 파일을 만들고 `WEB_PORT=9090`처럼 포트를 지정한 뒤 다시 실행합니다. 이 경우 접속 주소는 http://localhost:9090 입니다.
- **`secrets-init`이 실패함:** 비밀번호가 저장된 `secrets` 볼륨만 삭제된 경우입니다. 기존 DB에는 다시 접속할 수 없으므로 [초기화](#초기화)한 뒤 실행합니다. 자세한 이유는 `docker compose logs secrets-init`에서 확인합니다.

## 종료

데이터는 유지되며, 다시 실행하면 그대로 이어서 사용할 수 있습니다.

```
docker compose down
```

## 초기화

DB의 모든 데이터와 비밀번호를 삭제하며, 되돌릴 수 없습니다. 다음에 실행하면 계정 비밀번호가 새로 생성됩니다.

```
docker compose down -v
```
