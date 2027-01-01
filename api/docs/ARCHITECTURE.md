# 백엔드 아키텍처

구현할 구조와 흐름을 설명한다. 규칙은 [DOMAIN_RULES.md](../../docs/DOMAIN_RULES.md), 결정 이유는 [ADR](../../docs/adr/), 검증 방법은 [TEST_PLAN.md](TEST_PLAN.md), 유스케이스와 API 목록은 [USE_CASES.md](USE_CASES.md), 코드 규칙은 [CODE_CONVENTIONS.md](CODE_CONVENTIONS.md)에 있다. 이름은 [용어집](../../docs/DOMAIN_RULES.md#용어집)을 따른다.

## 1. 구성도

```mermaid
flowchart LR
  browser[브라우저] -->|HTTP, 한 주소| web[web<br/>화면 제공, /api 전달]
  web -->|/api| api[api<br/>Spring Boot]
  api --> db[(db<br/>PostgreSQL)]
  init[secrets-init<br/>한 번 실행하고 종료] -.비밀값 생성.-> secrets[(secrets 볼륨)]
  secrets -.읽기 전용.-> api
  secrets -.읽기 전용.-> db
  json[장소 JSON] -.시작할 때 읽음.-> api
```

- 시작 순서: `secrets-init` 완료 → `db` 준비 → `api` 준비 → `web`
- api는 Flyway → 초기 계정 추가 → 장소 JSON 불러오기(BR-06, BR-07)를 마친 뒤에 요청을 받는다. 하나라도 실패하면 종료한다.
- 상태 확인은 `GET /api/health`다. Actuator의 기본 경로를 `/api`로 바꿔 상태값만 응답하고 다른 기능은 열지 않는다. 화면과 api 컨테이너의 healthcheck가 함께 쓴다.
- 장소 JSON은 저장소의 `data/places.json`에 두고 api 컨테이너에 읽기 전용으로 연결한다. 이미지에 넣지 않으므로 파일을 고치고 다시 시작하면 반영된다(BR-06).
- 호스트에는 web 포트만 `127.0.0.1`로 연다.
- 관련 결정: [ADR 0005](../../docs/adr/0005_AUTHENTICATION.md), [ADR 0006](../../docs/adr/0006_SECRETS_AND_ACCOUNTS.md)

## 2. 모듈과 패키지

```mermaid
flowchart TD
  bootstrap --> booking & place & member
  booking --> place & member
  place --> member
  booking & place & member & bootstrap --> common
```

| 모듈 | 역할 |
|---|---|
| `bootstrap` | 실행 클래스, 공통 오류 처리, 동시 처리 한도 적용, API 명세, Flyway, `Clock`. 통합·동시성·아키텍처 테스트 |
| `booking` | 예약 규칙, 예약 이력, 예약이 필요한 조회(빈 장소 검색, 신청할 수 있는 시간, 장소 일정, 점검 영향 예약) |
| `place` | 장소 설정과 점검 상태, 장소 이력, JSON 불러오기, 시간대 없는 장소 탐색 |
| `member` | 계정과 역할, 로그인과 보안 설정, 초기 계정, 예약자 행 잠금 |
| `common` | 규칙 위반을 나타내는 `DomainException`, 오류 코드의 공통 형식 `ErrorCode`, 분류 `ErrorKind`, 새 ID를 만드는 `generateUuid()`, 동시 처리 수를 제한할 함수에 붙이는 `@LimitedConcurrency` |

`build.gradle.kts`는 루트와 다섯 모듈에만 둔다. Spring Boot 플러그인과 실행 파일 생성은 `bootstrap`에만 적용한다. 패키지는 다음과 같고, 쓸 클래스가 없는 계층은 만들지 않는다.

```text
kayak.booking
├── domain                      # Booking, BookingPeriod, 예약 규칙
├── application                 # 유스케이스와 트랜잭션
│   ├── dto                     # 유스케이스의 입력과 출력
│   └── port                    # 저장소, 조회 전용 포트
└── adapter
    ├── web                     # 컨트롤러
    │   └── dto                 # 요청과 응답
    ├── scheduler               # 만료 정리
    └── persistence             # JPA 엔티티, 저장소와 조회 구현
kayak.place
├── domain                      # Place, OperatingHours, BookingTerms
├── application (dto, port)
└── adapter
    ├── web (dto)
    ├── startup                 # 장소 JSON 불러오기
    └── persistence
kayak.member
├── domain                      # Member, MemberId, Role, Actor
├── application (dto, port)
└── adapter
    ├── security                # Spring Security 설정, 로그인 계정 조회, Actor 인자
    ├── startup                 # 초기 계정 추가
    ├── web (dto)
    └── persistence
```

- 의존 방향은 `adapter → application → domain`이다. 컨트롤러는 유스케이스를 직접 호출한다.
- 포트(`application/port`)는 DB처럼 외부와 만나는 경계에만 만든다. 다른 모듈의 application을 호출할 때는 만들지 않는다.
- 다른 애그리거트의 domain에서는 다음만 참조한다.

| 제공 | 타입 | 용도 |
|---|---|---|
| member | `MemberId`, `Role`, `Actor`(ID와 역할) | 예약자와 처리자 |
| place | `PlaceId`, `BookingTerms`, `OperatingHours` | 예약 판단에 필요한 장소 설정 |

- `Actor`는 member의 `adapter/security`가 로그인 정보에서 만들어 컨트롤러 인자로 넣는다.
- Spring Security는 member의 `adapter/security`와 `adapter/startup`(비밀번호 해시), bootstrap의 공통 오류 처리에서만 참조한다(ARCH-26).
- member의 domain에서 위 표에 없는 `Member`는 비밀번호 해시가 있어 `internal`로 선언한다. 다른 모듈이 쓰지 않는 유스케이스와 포트도 `internal`이다.

관련 결정: [ADR 0002](../../docs/adr/0002_MODULE_STRUCTURE.md), [ADR 0008](../../docs/adr/0008_DOMAIN_ENTITY_SEPARATION.md)

## 3. 애그리거트

세 애그리거트는 하나의 바운디드 컨텍스트에 속하며 서로 ID로만 참조한다.

### 애그리거트 하나로 지키는 규칙

| 애그리거트 | 지키는 것 | 규칙 |
|---|---|---|
| `Booking` | 권한과 본인 여부 | BR-02, BR-03, BR-24, BR-26, BR-29, BR-34~36 |
| | 시간, 길이, 인원(장소 설정은 `BookingTerms`로 받음) | BR-11, BR-13~19, BR-22 |
| | 상태 전이와 점검 중 제한 | BR-23, BR-25, BR-27, BR-30~33, BR-37~39 |
| `Place` | 설정값 검증과 변경 | BR-07, BR-08 |
| `Member` | 역할은 두 가지이며 바꾸지 않음 | BR-01 |

### 애그리거트 하나로 지킬 수 없는 규칙

| 규칙 | 이유 | 보장하는 위치 |
|---|---|---|
| BR-12 같은 장소의 겹침 | 다른 예약을 봐야 함 | 장소 행 잠금 + `ex_booking_place` |
| BR-20 연속 예약 합산 | 같은 사람의 앞뒤 예약을 봐야 함 | 장소 행 잠금 안에서 조회한 뒤 도메인이 합산 |
| BR-21 한 사람의 동시 예약 | 다른 장소의 예약을 봐야 함 | 예약자 행 잠금 + `ex_booking_booker` |
| BR-27 만료가 다른 예약을 막지 않음 | 저장된 상태가 늦게 바뀜 | 저장 직전 만료 ([ADR 0004](../../docs/adr/0004_PENDING_EXPIRATION.md)) |
| BR-37 점검과 신청·승인의 순서 | 장소와 예약을 함께 봐야 함 | 장소 행 잠금 |
| BR-09 설정 변경은 소급하지 않음 | 두 애그리거트에 걸침 | 장소 변경은 예약을 수정하지 않음 |
| BR-06 없는 장소만 추가 | 전체 장소를 봐야 함 | place application + 기본 키 |
| BR-41 동시 요청 | 여러 요청에 걸침 | 6장의 잠금 순서 |

### 기능별로 필요한 다른 애그리거트

| 기능 | 수정 | 잠그고 읽음 | 조회 쿼리로 읽음 |
|---|---|---|---|
| 신청, 변경 | Booking | Member(예약자), Place | - |
| 승인 | Booking | Place | - |
| 거절, 취소, 조기 반납, 조기 종료 | Booking | - | - |
| 장소 설정 변경 | Place | - | - |
| 장소 탐색(시간대 없음, BR-05) | - | - | Place |
| 빈 장소 검색(BR-05), 장소 일정(BR-44), 점검 영향 예약(BR-47) | - | - | Booking, Place, Member(이름) |
| 신청할 수 있는 시간(BR-48) | - | - | Booking, Place. 도메인 객체로 읽음(ADR 0009) |
| 내 예약(BR-45) | - | - | Booking, Place |
| 승인 대기 목록(BR-28), 예약 상세(BR-43) | - | - | Booking, Place, Member(이름) |
| 예약 이력(BR-40) | - | - | Booking, Member(이름) |
| 장소 설정 이력(BR-40) | - | - | Place, Member(이름) |

예약을 하나만 수정한다는 원칙의 예외는 신청·변경할 때의 만료 저장뿐이다(ADR 0004). 조회의 조인은 [ADR 0009](../../docs/adr/0009_CROSS_AGGREGATE_QUERY.md)를 따른다.

## 4. ERD

```mermaid
erDiagram
  member ||--o{ booking : "예약자"
  place ||--o{ booking : ""
  booking ||--o{ booking_history : ""
  place ||--o{ place_history : ""
  member |o--o{ booking_history : "처리자"
  member ||--o{ place_history : "변경자"

  member {
    uuid id PK
    text login_id UK
    text name
    text password_hash
    text role "MEMBER, ADMIN"
  }
  place {
    text id PK "RM-101"
    text name
    text building
    int floor
    int capacity "1 이상"
    text_array amenities
    int open_minute "NULL 가능"
    int close_minute "NULL 가능"
    int max_booking_minutes "NULL 또는 30 이상"
    boolean requires_approval
    text status "ACTIVE, MAINTENANCE"
    text note "NULL 가능"
    bigint version
  }
  booking {
    uuid id PK
    text place_id FK
    uuid booker_id FK
    timestamptz start_at
    timestamptz end_at
    timestamptz original_end_at "원래 종료 시각"
    text title
    text purpose
    int attendee_count "1 이상"
    text status
    timestamptz created_at
    bigint version
  }
  booking_history {
    uuid id PK
    uuid booking_id FK
    uuid actor_id FK "NULL이면 시스템"
    text action
    text reason "NULL 가능"
    jsonb before
    jsonb after
    timestamptz occurred_at
  }
  place_history {
    uuid id PK
    text place_id FK
    uuid actor_id FK
    jsonb before
    jsonb after
    timestamptz occurred_at
  }
```

ERD에 나타나지 않는 제약은 다음과 같다. 범위는 종료를 포함하지 않는 `[)`이고 `btree_gist` 확장이 필요하다.

```sql
CONSTRAINT ex_booking_place EXCLUDE USING gist
  (place_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status IN ('PENDING', 'CONFIRMED')),
CONSTRAINT ex_booking_booker EXCLUDE USING gist
  (booker_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status IN ('PENDING', 'CONFIRMED')),
CHECK (start_at < end_at),
CHECK (end_at <= original_end_at)
```

- 운영시간의 제약과 24:00, `NULL`의 저장 방식은 [ADR 0007](../../docs/adr/0007_TIME_STORAGE.md)에 있다.
- 원래 종료 시각은 `original_end_at`에 저장한다(BR-45). 신청과 변경은 `end_at`과 같은 값을 넣고, 조기 반납과 조기 종료는 `end_at`만 줄인다. 이력에서 계산하지 않는 이유는 "내 예약"을 이 값으로 거르고 페이지를 나누기 때문이다. 겹침 검사와 EXCLUDE 제약은 `end_at`만 쓴다.
- 조기 반납과 조기 종료의 구분과 사유는 이력에서 읽는다([ADR 0010](../../docs/adr/0010_HISTORY_STORAGE.md)).
- 상태와 역할은 `text`와 `CHECK`로 저장한다. 이용 중과 종료는 저장하지 않고 계산한다(BR-39).
- 계정, 예약, 이력의 ID는 저장하기 전에 애플리케이션이 UUIDv7로 만든다([ADR 0012](../../docs/adr/0012_APPLICATION_GENERATED_ID.md)). 만료 정리와 승인 대기 목록을 위해 `(status, start_at)` 인덱스를, "내 예약"을 위해 `(booker_id, start_at, id)` 인덱스를 둔다.
- 장소와 시간으로 승인 대기와 확정을 찾는 조회는 따로 인덱스를 두지 않고 겹침 제약의 인덱스를 쓴다. 이유와 측정값은 [문제 해결 기록 0001](../../docs/troubleshooting/0001_BOOKING_TIME_RANGE_QUERY.md)에 있다.

## 5. 예약 흐름

### 신청

```mermaid
sequenceDiagram
  participant C as 컨트롤러
  participant S as CreateBookingUseCase
  participant M as MemberLockService
  participant P as PlaceLockService
  participant D as DB
  C->>S: 신청(Actor, 내용)
  Note over S,D: 트랜잭션 시작
  S->>M: lockForBooking(예약자)
  S->>P: lockForBooking(장소)
  P-->>S: BookingTerms
  S->>S: 점검 중(BR-37)과 30분 단위(BR-11) 확인
  S->>D: 겹치는 PENDING을 ID순으로 잠금
  S->>S: 현재 시각을 한 번 읽음
  S->>D: 시작 시각이 지난 PENDING을 만료로 저장하고 flush
  S->>D: 겹치거나 이어진 예약 조회
  S->>S: 도메인 규칙 검사, 상태 결정(BR-23)
  S->>D: 예약 저장하고 flush
  Note over S,D: 커밋
  S-->>C: 예약과 버전
```

### 변경

1. 예약의 예약자 ID, 장소 ID, 버전만 읽는다. 엔티티는 읽지 않는다.
2. 예약자 → 변경 후 장소를 잠근다.
3. 변경할 예약과 새 시간대에 겹치는 `PENDING`을 한 쿼리에서 ID순으로 잠그고, 현재 시각을 읽는다.
4. 본인인지(BR-29), `expectedVersion`이 같은지(BR-42), 바꿀 수 있는 상태인지(BR-29) 순서로 확인한다. 1번과 장소나 버전이 달라졌으면 불일치로 거절한다.
5. 값이 모두 같으면 저장하지 않고 성공으로 응답한다(BR-33).
6. 점검 중 제한(BR-38)을 확인하고, 바꾼 항목에 따라 다시 검사한다(BR-32).
7. 확정이 승인 대기로 바뀌는데 안내를 확인하지 않은 요청이면 거절한다(BR-31).
8. 만료를 저장하고 `flush`한 뒤, 예약과 이력을 저장한다.

### 승인

1. 예약의 장소 ID와 버전만 읽는다.
2. 장소 → 예약 순서로 잠그고 현재 시각을 읽는다. 예약자는 잠그지 않는다.
3. 본인 예약이면 거절한다(BR-24). 1번과 장소나 버전이 달라졌거나 `expectedVersion`과 다르면 불일치로 거절한다.
4. 시작 전의 승인 대기인지(BR-25, BR-27), 점검 중이 아닌지(BR-37) 순서로 확인한다.
5. 확정과 이력을 저장한다.

## 6. 트랜잭션과 잠금

- 트랜잭션은 유스케이스의 `execute` 하나다. 격리 수준은 `READ COMMITTED`로 명시하고 OSIV는 끈다.
- 잠금은 항상 아래 표의 왼쪽에서 오른쪽 순서로 얻는다. 현재 시각은 마지막 잠금 뒤에 한 번만 읽는다(BR-10).

| 작업 | 1. 예약자 | 2. 장소 | 3. 예약(ID순) |
|---|---|---|---|
| 신청 | ○ | ○ | 겹치는 `PENDING` |
| 변경 | ○ | 변경 후 장소 | 대상 예약 + 겹치는 `PENDING` |
| 승인 | - | ○ | 대상 예약 |
| 거절, 취소, 조기 반납, 조기 종료 | - | - | 대상 예약 |
| 만료 정리 | - | - | 시작 시각이 지난 `PENDING` (`SKIP LOCKED`) |
| 장소 설정 변경 | - | ○ | - |

- 만료 정리만 현재 시각을 잠그기 전에 읽는다. 대상을 찾는 조건에 시각이 필요하고, 잠긴 예약은 기다리지 않고 건너뛴다.
- 겹치는 `PENDING`은 같은 장소이거나 예약자가 같은 예약이다. 시작 시각이 지났는지는 잠근 뒤에 판단한다.
- 잠금은 JPA의 `PESSIMISTIC_WRITE`로 건다. Hibernate는 PostgreSQL에서 `for no key update`를 만든다. INF-02로 확인한다. `SKIP LOCKED`도 같은 잠금 강도로 쓴다.
- 장소를 잠그는 작업은 트랜잭션을 시작하기 전에 동시 처리 한도를 함께 통과한다. 한 장소에 요청이 밀려도 다른 요청이 쓸 DB 연결을 남긴다([ADR 0013](../../docs/adr/0013_LIMITED_CONCURRENCY.md)).
- DB 연결을 기다리는 시간은 잠금 대기 제한보다 길게 둔다([ADR 0014](../../docs/adr/0014_DB_CONNECTION_POOL.md)).
- 쿼리 하나의 실행 시간을 제한하고 마이그레이션은 제외한다([ADR 0015](../../docs/adr/0015_QUERY_TIMEOUT.md)).
- 잠그는 메서드는 `lockForBooking`처럼 이름에 의도를 드러낸다. 잠그지 않는 조회와 이름을 섞지 않는다.

관련 결정: [ADR 0003](../../docs/adr/0003_BOOKING_CONCURRENCY.md), [ADR 0004](../../docs/adr/0004_PENDING_EXPIRATION.md)

## 7. 화면과 현재 내용의 일치 확인

| 기능 | `expectedVersion` | 비교 대상 |
|---|---|---|
| 예약 변경 | 필수 | 예약 |
| 승인, 거절 | 필수 | 예약 |
| 관리자 취소, 조기 종료 | 필수 | 예약 |
| 장소 설정 변경 | 필수 | 장소 |
| 신청, 본인 취소, 조기 반납 | 받지 않음(BR-42) | - |

- 요청 본문으로 받고 빠지면 400, 다르면 409다. 조회 응답에는 요청할 수 있는 사람에게만 `version`을 넣는다. 타인의 예약을 보는 구성원에게는 넣지 않는다(BR-04).
- 재승인 안내 확인은 별도 값(`reapprovalConfirmed`)으로 받는다. 버전은 같아도 장소 설정이 바뀔 수 있기 때문이다(BR-31).

## 8. 인증과 인가

| 확인 | 위치 |
|---|---|
| CSRF | member의 Spring Security. 로그인과 로그아웃을 포함해 상태를 바꾸는 모든 요청 |
| 로그인 여부 | member의 Spring Security. 로그인과 상태 확인을 뺀 모든 경로 |
| 역할(관리자 기능) | 유스케이스의 시작 부분. URL 규칙에만 의존하지 않음 |
| 본인 여부, 본인 예약 승인 금지 | booking 도메인. `Actor`로 판단 |
| 타인 예약의 공개 범위(BR-04) | booking 조회. 예약 ID, 제목, 목적, 인원, 상태, 버전은 `details` 하나에 모으고, 볼 수 있는지는 도메인의 함수 하나로 판단해 볼 수 없으면 `details` 전체를 비움 |

관리자가 본인 예약을 끝낼 때는 예약자 기능(취소, 조기 반납)을 쓴다. 관리자용 취소와 조기 종료는 타인 예약만 받는다(BR-36).

## 9. 이력과 오류 응답

- 이력(BR-08, BR-40)은 변경과 같은 트랜잭션에 저장한다. 저장 방식은 [ADR 0010](../../docs/adr/0010_HISTORY_STORAGE.md)에 있다.
- 오류는 RFC 9457 `ProblemDetail`로 응답하고, 화면이 구분할 수 있게 `code`를 넣는다. 코드 목록, 확인 순서, 403과 404의 기준은 [USE_CASES.md 3장](USE_CASES.md#3-오류)에 있다. 예상하지 못한 오류의 내부 내용은 응답에 넣지 않는다.

| 상태 | 쓰는 경우 |
|---|---|
| 400 | 형식 오류, 필수값 누락, 시간대 없는 시각, 조회 한도 초과(BR-44, BR-46) |
| 401, 403 | 로그인하지 않음, CSRF 토큰 없음, 권한 없음 |
| 404 | 예약이나 장소가 없음 |
| 409 | 겹침(BR-12), 동시 예약(BR-21), 버전 불일치(BR-42), 허용하지 않는 상태 전이, 재승인 안내 미확인(BR-31) |
| 422 | 시간, 기간, 길이, 합산, 정원, 점검 등 그 밖의 규칙 위반. 장소 설정값, 검색 시간대, 거꾸로 된 일정 기간 포함 |
| 500 | 예상하지 못한 오류 |
| 503 | 교착, 잠금 대기 초과, 동시 처리 한도 초과, DB 연결 대기 초과, 쿼리 시간 초과 |

- 규칙 위반의 상태는 `ErrorKind`로 정한다. `INVALID` 400, `FORBIDDEN` 403, `NOT_FOUND` 404, `CONFLICT` 409, `RULE_VIOLATION` 422다. 401, 500, 503은 규칙 위반이 아니므로 분류에 없고 bootstrap이 직접 정한다.
- 저장 어댑터는 저장할 때마다 `flush`한다. 사전 검사를 통과한 뒤 EXCLUDE 제약을 위반하면 제약 이름으로 겹침과 동시 예약을 구분해 409로 바꾸고, 잠금 절차에 빈틈이 있다는 뜻이므로 경고 로그를 남긴다.
- 겹침 응답에는 상대 예약의 상태나 내용을 넣지 않는다(BR-04).
- 변경이 여러 이유로 실패하면 규칙 위반을 먼저 알리고, 저장할 수 있을 때만 재승인 안내를 요구한다. 안내를 확인하고도 실패하는 일을 줄인다.
- 503은 자동으로 재시도하지 않는다. 동시 처리 한도 초과만 경고 로그로, 나머지는 오류 로그로 남긴다.
- API 명세는 코드에서 OpenAPI로 생성해 `GET /api/docs`(JSON)와 `GET /api/docs.yaml`로 제공한다. 로그인해야 볼 수 있고 Swagger UI는 넣지 않는다.

## 10. 라이브러리 버전

2026-12-29에 확인했다. 선택 이유는 [ADR 0001](../../docs/adr/0001_STACK_SELECTION.md)에 있다.

| 구분 | 버전 | 확인한 지원 범위 | 출처 |
|---|---|---|---|
| Spring Boot | 4.2.1 | Java 17~27, Kotlin 2.2 이상, Gradle 8.14 이상과 9.x | [요구 사항](https://docs.spring.io/spring-boot/system-requirements.html), [Kotlin](https://docs.spring.io/spring-boot/reference/features/kotlin.html) |
| Kotlin | 2.4.21 | Boot 관리 버전 | [Boot 4.2.1 BOM](https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.1/spring-boot-dependencies-4.2.1.pom) |
| Gradle | 9.7.0 | Kotlin 2.4.20~2.4.21은 7.6.3~9.7.0 | [Kotlin Gradle 플러그인](https://kotlinlang.org/docs/gradle-configure-project.html) |
| `kotlin-jpa` | 2.4.21 | 2.3.20부터 all-open 자동 적용 | [Kotlin 2.3.20](https://kotlinlang.org/docs/whatsnew2320.html) |
| Spring Framework / Security | 7.1.1 / 7.2.1 | Boot 관리 버전 | Boot 4.2.1 BOM |
| Hibernate | 7.4.18.Final | Boot 관리 버전 | Boot 4.2.1 BOM |
| Jackson | 3.2.3 | Boot 관리 버전은 3.1.9지만 springdoc이 쓰는 `swagger-core`가 올린다 | `gradlew :bootstrap:dependencyInsight --configuration runtimeClasspath --dependency jackson-databind` |
| PostgreSQL | 18.7 | Flyway 검증 버전 9.2, 18 | [Docker 이미지](https://hub.docker.com/_/postgres), [Flyway](https://documentation.red-gate.com/fd/postgresql-database-277579325.html) |
| PostgreSQL JDBC | 42.7.15 | Boot 관리 버전 | Boot 4.2.1 BOM |
| Flyway | 12.11.0 | `flyway-database-postgresql` 모듈 필요 | Boot 4.2.1 BOM, Flyway 문서 |
| Testcontainers | 2.0.5 | Boot 관리 버전 | Boot 4.2.1 BOM |
| JUnit | 6.1.3 | Boot 관리 버전 | Boot 4.2.1 BOM |
| ArchUnit | 1.5.1 | JDK 25는 1.4.1부터, JUnit 6용 `archunit-junit6`는 1.5.0부터 | [1.4.1](https://github.com/TNG/ArchUnit/releases/tag/v1.4.1), [1.5.0](https://github.com/TNG/ArchUnit/releases/tag/v1.5.0) |
| Eclipse Temurin | 25.0.5.1_2 | 빌드는 `jdk-noble`, 실행은 `jre-alpine-3.24` 이미지 | [Docker 이미지](https://hub.docker.com/_/eclipse-temurin) |
| nginx | 1.30.9 | 안정 버전(stable)의 `alpine` 이미지 | [Docker 이미지](https://hub.docker.com/_/nginx) |
| springdoc-openapi | 3.3.1 | Boot 4.2.x는 3.2.1~3.3.x | [springdoc](https://springdoc.org/) |

ArchUnit 문서에는 Kotlin 지원이 따로 적혀 있지 않다. JDK 25와 Kotlin 2.4.21로 컴파일한 코드로 규칙 29개를 일부러 위반해 모두 실패하는 것을 확인했다([TEST_PLAN.md](TEST_PLAN.md#아키텍처-검사)).

## 11. 알려진 한계

규칙의 한계는 [REQUIREMENTS.md](../../docs/REQUIREMENTS.md#알려진-한계)에 있다. 여기에는 구현 방식에서 생기는 한계만 적는다.

- api는 한 대로 실행한다고 가정한다. 여러 대면 세션 저장소를 바꾸고 서버 사이의 시계 차이를 다뤄야 한다. 예약의 잠금과 제약은 DB에 있어 그대로 유효하다.
- 만료 이력은 시작 시각보다 늦게, 보통 1분 안에 저장된다.
- 같은 장소의 신청은 차례로 처리되므로 한 장소에 요청이 몰리면 대기가 늘고, 자리나 잠금을 3초 넘게 기다리면 503이다. 밀린 신청이 조회에 필요한 DB 연결과 서버의 제한된 요청 스레드를 차지하지는 않지만, 다른 장소의 신청은 함께 기다릴 수 있다(ADR 0013).
- 재시작하면 로그아웃되고, 초기 계정은 비밀번호를 함께 쓴다(ADR 0005, ADR 0006).
- domain의 외부 기술 참조는 컴파일이 아니라 테스트에서 드러난다(ADR 0002).
