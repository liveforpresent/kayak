# 코드 규칙

백엔드 코드의 패키지, 엔티티 변환, 이름과 계층별 작성 규칙을 정한다. 모듈과 패키지의 전체 구조는 [ARCHITECTURE.md 2장](ARCHITECTURE.md#2-모듈과-패키지), 용어의 영어 이름은 [용어집](../../docs/DOMAIN_RULES.md#용어집)이 원본이다.

ARCH 번호가 있는 규칙은 [ArchUnit으로 검사](TEST_PLAN.md#아키텍처-검사)한다. 나머지는 리뷰에서 확인한다.

## 1. 패키지

- adapter는 방향이 아니라 기술 이름으로 나눈다. 예: `adapter/web`, `adapter/persistence`. `in`은 Kotlin 예약어라 패키지 이름에 쓰면 매번 백틱이 필요하다.
- application은 다음과 같이 나눈다. 루트를 열면 기능 목록이 바로 보이고, 입력과 출력을 두는 방식이 `adapter/web/dto`와 같다.

| 위치 | 두는 클래스 |
|---|---|
| `application` 루트 | 유스케이스와 [6장에서 허용한 공통 처리·공개 기능 클래스](#유스케이스가-아닌-application-클래스)만 |
| `application/dto` | Command, Query, Result |
| `application/port` | 포트. 나가는 방향만 있으므로 `in`과 `out`으로 나누지 않는다 |

- 유스케이스별 폴더나 `command`, `query`, `result` 폴더로 더 나누지 않는다(ARCH-14).
- ArchUnit은 이름이 `UseCase`, `Command`, `Query`, `Result`로 끝나는 클래스의 위치만 검사한다. 루트와 dto에 그 밖의 클래스가 섞였는지는 리뷰에서 확인한다.

## 2. JPA 엔티티 변환

분리한 이유와 버전 전달은 [ADR 0008](../../docs/adr/0008_DOMAIN_ENTITY_SEPARATION.md)에 있다.

변환은 JPA 엔티티 클래스 안에 둔다. 별도 Mapper나 확장 함수를 만들지 않는다. 필드와 변환 코드가 붙어 있어야 필드를 추가할 때 빠뜨리기 어렵다.

| 함수 | 쓰는 경우 |
|---|---|
| `toDomain()` | 엔티티를 애그리거트로 바꾼다 |
| `from()` (`companion object`) | **새 애그리거트를 저장할 때만** 엔티티를 만든다 |
| `apply()` | 수정할 때, 조회한 엔티티에 애그리거트의 값을 반영한다 |

```kotlin
// 구조만 보여주는 예시. 필드는 생략했다.
@Entity
internal class BookingJpaEntity(/* 컬럼 */) {
    fun toDomain(): Booking = Booking.restore(/* 저장된 값과 버전 */)

    fun apply(booking: Booking) {
        // 바뀔 수 있는 값만 옮긴다. ID와 버전은 옮기지 않는다.
    }

    companion object {
        fun from(booking: Booking): BookingJpaEntity = BookingJpaEntity(/* 새 예약의 값 */)
    }
}
```

- 수정할 때 `from()`으로 새 엔티티를 만들지 않는다. 조회한 버전을 잃어 충돌을 찾지 못하거나 불필요한 조회와 저장이 생긴다. 버전이 유지되는지는 [INF-06](TEST_PLAN.md#기반-확인)으로 확인한다.
- 도메인에는 저장된 값을 되살리는 복원 함수를 두고 `internal`로 선언한다. 다른 모듈이 규칙 검사를 건너뛰고 애그리거트를 만들지 못하게 한다.
- 신청할 때만 적용하는 규칙은 복원할 때 검사하지 않는다. 검사하면 시작 시각이 지난 예약이나 설정이 바뀐 장소의 예약을 읽지 못한다.
- 도메인은 JPA 엔티티를 알지 못한다(ARCH-01). 변환 함수는 모두 엔티티 쪽에 있다.

## 3. 클래스 이름

`{행위}`는 [USE_CASES.md 1장](USE_CASES.md#1-유스케이스)의 코드 이름을 대문자로 시작해 쓴다. 예약 신청은 `CreateBooking`이다. 도메인 함수는 대상을 붙이지 않고 용어집의 행위 이름을 쓴다. 예: `ApproveBookingUseCase`가 `Booking.approve()`를 부른다.

| 대상 | 이름 | 예 | 검사 |
|---|---|---|---|
| 애그리거트, 값 객체 | 접미사 없음 | `Booking`, `BookingPeriod` | |
| 유스케이스 | `{행위}UseCase` | `CreateBookingUseCase` | ARCH-14 |
| 유스케이스 입력 | `{행위}Command` 또는 `{행위}Query` | `CreateBookingCommand`, `SearchPlacesQuery` | ARCH-14 |
| 유스케이스 출력 | `{행위}Result` | `CreateBookingResult` | ARCH-14 |
| 포트 | `{애그리거트}Repository` | `BookingRepository` | ARCH-10 |
| 조회 전용 포트 | `{애그리거트}QueryRepository` | `BookingQueryRepository` | ARCH-10 |
| 포트 구현체 | `{애그리거트}PersistenceAdapter` | `BookingPersistenceAdapter` | ARCH-11 |
| 조회 전용 포트 구현체 | `{애그리거트}QueryPersistenceAdapter` | `BookingQueryPersistenceAdapter` | ARCH-11 |
| Spring Data 인터페이스 | `{애그리거트}JpaRepository` | `BookingJpaRepository` | ARCH-12 |
| JPA 엔티티 | `{애그리거트}JpaEntity` | `BookingJpaEntity` | ARCH-12 |
| 컨트롤러 | `{대상}Controller` | `BookingController` | ARCH-13 |
| 관리자용 컨트롤러 | `Admin{대상}Controller` | `AdminBookingController` | ARCH-13 |
| 웹 요청, 응답 | `{행위}Request`, `{행위}Response` | `CreateBookingRequest` | ARCH-14 |
| 오류 코드 | `{애그리거트}ErrorCode` | `BookingErrorCode` | |

- `Impl`, `Manager`, `Helper`, `Util`은 쓰지 않는다. 무슨 일을 하는지 드러나지 않는다(ARCH-15).
- ArchUnit은 접미사와 위치만 검사한다. 앞부분이 맞는 행위나 애그리거트인지, 관리자용에 `Admin`이 붙었는지는 리뷰에서 확인한다.

## 4. 테스트 이름

| 대상 | 이름 | 예 |
|---|---|---|
| 테스트 클래스 | `{대상}Test` | `BookingPeriodTest` |
| 동시성 테스트 클래스 | `{대상}ConcurrencyTest` | `CreateBookingConcurrencyTest` |

테스트 함수 이름에는 BR 번호와 상황을 한국어로 적는다. JVM에서는 백틱 안에도 `:`, `.`, `/` 등을 쓸 수 없으므로 번호 뒤는 띄어쓰기로 구분한다.

```kotlin
@Test
fun `BR-12 맞닿은 예약은 함께 예약할 수 있다`() { /* ... */ }
```

## 5. 도메인

- 상태는 `approve()`처럼 의미 있는 이름의 함수로만 바꾼다. 밖에서 값을 직접 바꾸면 규칙 검사를 건너뛴다(ARCH-22).
- 현재 시각은 파라미터로 받고 `Clock`이나 시스템 시각을 읽지 않는다. 한 요청은 한 시각으로 판단해야 한다(BR-10, ARCH-09, ARCH-23). [ID 생성 함수](#8-id)만 예외다.
- 규칙 위반은 `{애그리거트}ErrorCode`를 담은 `DomainException`으로 알린다. 코드는 [USE_CASES.md 3장](USE_CASES.md#3-오류)을 따른다.

## 6. 유스케이스

유스케이스마다 클래스를 나누는 이유는 [ADR 0011](../../docs/adr/0011_USE_CASE_CLASSES.md)에 있다.

- 유스케이스 하나에 클래스 하나를 두고, 공개 함수는 `execute` 하나다(ARCH-16). booking, place, member에서는 `USE_CASES.md`의 번호와 클래스가 하나씩 대응한다.
- 유스케이스 클래스를 만들지 않는 예외는 로그인과 로그아웃뿐이다. Spring Security가 처리한다. 로그인할 때의 계정 조회만 어댑터가 포트를 직접 쓴다. 이유는 [ADR 0005](../../docs/adr/0005_AUTHENTICATION.md)에 있다.
- 조회도 처리와 똑같이 나눈다. `BookingService`처럼 여러 기능을 모은 클래스는 만들지 않는다.
- 유스케이스의 인터페이스는 만들지 않는다(ARCH-16). 구현이 하나뿐이다. 인터페이스는 포트에만 둔다.
- 트랜잭션은 `execute`에서 시작한다. 잠금부터 저장까지 한 트랜잭션이어야 한다(ARCH-18).
- `execute`에는 조회, 도메인 호출, 저장의 흐름만 업무 순서대로 적는다. 업무 규칙은 도메인에 둔다.
- 잠금 순서와 시각을 읽는 시점은 `execute`에서 보여야 한다. 다른 클래스에 숨으면 [순서](ARCHITECTURE.md#6-트랜잭션과-잠금)가 틀려도 알아채기 어렵다.
- 생성자에는 그 유스케이스가 실제로 쓰는 의존성만 받는다.
- 길어지면 `private` 함수로 나눈다.
- 다른 유스케이스를 호출하지 않는다. 트랜잭션과 잠금 순서가 섞인다(ARCH-17).
- 코드가 비슷하다는 이유만으로 두 유스케이스를 합치지 않는다. 잠금, 권한, 규칙이 다르면 따로 둔다.
- Command, Query, Result는 `data class`로 만든다(ARCH-19). 돌려줄 값이 없으면 Result를 만들지 않는다.
- Result에 담을 수 있는 도메인 타입은 `MemberId` 같은 ID 값 클래스와 `Role` 같은 enum뿐이다. ID는 Response로 바꿀 때 기본 타입으로 풀어낸다.
- 애그리거트와 그 밖의 도메인 객체, JPA 엔티티는 Result에 담지 않는다. 필요한 값만 꺼내 기본 타입으로 담는다. 예: `BookingPeriod` 대신 시작과 종료 시각. 그대로 담으면 내부 구조가 응답까지 퍼지고, 숨겨야 할 값이 드러날 수 있다(BR-04, ARCH-20). ArchUnit은 애그리거트와 JPA 엔티티만 찾으므로 그 밖의 도메인 객체는 리뷰에서 확인한다.

### 유스케이스가 아닌 application 클래스

다음 두 경우에만 만든다.

| 경우 | 예 |
|---|---|
| 여러 유스케이스가 함께 쓰는 처리 | 이력 기록 |
| 다른 애그리거트에 공개하는 기능 | 예약을 위한 장소 잠금과 조건 조회 |

- 이름은 하는 일을 드러낸다. 예: `PlaceService`가 아니라 `PlaceLockService`
- 여러 유스케이스에 중복된 코드가 업무 규칙이면 domain으로, 공통 처리면 이 클래스로 옮긴다.
- 컨트롤러는 이 클래스를 호출하지 않는다. 컨트롤러가 application에서 참조하는 것은 `UseCase`, `Command`, `Query`, `Result`뿐이다(ARCH-24).

클래스를 나누는 기준, `USE_CASES.md`와의 대응, 생성자의 의존성, 중복 코드의 위치는 자동으로 검사할 수 없어 리뷰에서 확인한다.

## 7. 어댑터

- 컨트롤러는 요청 변환, 유스케이스 호출, 응답 변환만 한다.
- 웹 요청과 응답은 Command, Query, Result와 따로 만든다. API 형식과 유스케이스를 따로 바꿀 수 있다(ARCH-21).
- 업무 규칙을 넣거나 트랜잭션을 시작하지 않는다(ARCH-18).
- 클래스는 `internal`로 선언한다. 이유는 [ADR 0002](../../docs/adr/0002_MODULE_STRUCTURE.md)에 있다. 바이트코드로는 구분되지 않으므로 리뷰에서 확인한다.

### 요청, 응답과 유스케이스 입출력의 파일

API가 늘어도 컨트롤러는 요청의 흐름만 보여주고, DTO의 변경을 따로 확인할 수 있게 한다.

- 웹 요청과 응답은 컨트롤러 파일에 정의하지 않고 `adapter/web/dto`에 둔다(ARCH-14).
- `Request`, `Response`, `Command`, `Query`, `Result`는 클래스 하나에 파일 하나를 만들고, 파일 이름은 클래스 이름과 같게 한다(ARCH-25).
- 한 클래스에서만 쓰는 하위 항목은 그 클래스 안에 중첩해 선언할 수 있다.
- 변환 함수는 웹 쪽에 둔다. Result를 바꾸는 `from()`은 Response의 `companion object`에, Command나 Query로 바꾸는 `toCommand()`, `toQuery()`는 Request 안에 둔다. 위치는 리뷰에서 확인한다.

```kotlin
// 구조만 보여주는 예시. 필드는 생략했다.
internal data class CreateBookingRequest(/* 요청 값 */) {
    fun toCommand(actor: Actor): CreateBookingCommand = CreateBookingCommand(/* ... */)
}

internal data class CreateBookingResponse(/* 응답 값 */) {
    companion object {
        fun from(result: CreateBookingResult): CreateBookingResponse = CreateBookingResponse(/* ... */)
    }
}
```

## 8. ID

이유와 버린 대안은 [ADR 0012](../../docs/adr/0012_APPLICATION_GENERATED_ID.md)에 있다.

### 만들기

- ID는 저장하기 전에 애플리케이션이 UUIDv7로 만든다. 시퀀스, IDENTITY, DB의 UUID 함수나 기본값은 쓰지 않는다. `@GeneratedValue`는 자동으로 찾고(ARCH-27), SQL의 `nextval`이나 기본값은 ArchUnit으로 찾기 어려우므로 리뷰에서 확인한다. 이미 저장된 행의 ID를 바꾼 V6 마이그레이션만 예외다.
- 만드는 코드는 common의 `generateUuid()` 하나뿐이다(ARCH-28). 실험 기능인 `Uuid.generateV7()`의 사용 동의(`@OptIn`)도 그 파일에만 둔다.
- 유스케이스가 `BookingId.generate()`처럼 ID 클래스의 함수를 부른다. 도메인 객체는 만들어진 ID를 받기만 한다. `generate()`는 다른 모듈에서 부르지 못하게 `internal`로 선언한다.
- 이력의 ID는 참조하는 곳이 없으므로 ID 클래스를 만들지 않고, 저장 어댑터가 `generateUuid()`로 만든다.
- 외부에서 정해진 ID는 그대로 쓴다. 지금은 장소 ID(`RM-101`)뿐이다.

```kotlin
@JvmInline
internal value class BookingId(val value: Uuid) {
    companion object {
        internal fun generate(): BookingId = BookingId(generateUuid())
    }
}
```

### 쓰기

| 위치 | 타입 |
|---|---|
| 도메인 | `kotlin.uuid.Uuid`를 감싼 ID 클래스 |
| JPA 엔티티, DB | `java.util.UUID`, `uuid` |
| API | 문자열 |

- API로 받은 ID의 형식이 틀리면 400 `INVALID_REQUEST`, 형식은 맞지만 없으면 404다.
- ID에서 시각을 꺼내 쓰지 않는다. 신청 시각은 `created_at`으로만 판단한다. 정렬에서는 다른 기준이 모두 같을 때 순서를 고정하는 용도로만 쓴다. 예약을 ID순으로 잠그는 것([ARCHITECTURE.md 6장](ARCHITECTURE.md#6-트랜잭션과-잠금))은 시각과 관계없이 순서만 고정하므로 괜찮다.
- 생성 함수가 시스템 시각을 읽는 것은 허용한다. 업무 판단에 쓰지 않기 때문이다. 업무 시각은 `Clock`에서 읽는다.
- ID에 생성 시각이 들어 있으므로 구성원에게 보이는 타인의 일정에는 예약 ID를 넣지 않는다(BR-04).
- ID를 안다는 이유로 권한 확인을 생략하지 않는다.
