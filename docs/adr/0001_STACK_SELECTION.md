# 0001. 스택과 버전 선택

- **상태:** 승인 (2026-12-29)
- **범위:** api
- **관련 규칙:** 없음 (REQ-13, REQ-15)

## 배경

예약 규칙이 많아 값 객체와 `null` 구분이 중요하고, 동시성은 실제 PostgreSQL로 검증해야 한다. 라이브러리 조합은 공식 문서로 지원 여부를 확인할 수 있어야 한다.

## 결정

- Kotlin 2.4.21, JDK 25, Spring Boot 4.2.1을 쓴다. Kotlin은 Spring Boot가 관리하는 버전을 따른다.
- Gradle은 9.7.0을 쓴다. Kotlin 2.4.21 플러그인이 완전히 지원하는 범위(7.6.3~9.7.0)의 최신이다.
- PostgreSQL은 18.7을 쓴다. compose와 Testcontainers가 같은 이미지 태그 `postgres:18.7-alpine3.25`를 쓴다. Flyway가 검증했다고 밝힌 최신 주 버전이 18이다.
- `kotlin-spring`과 `kotlin-jpa` 플러그인을 쓴다. `kotlin("plugin.jpa")`는 2.3.20부터 `Entity`, `Embeddable`, `MappedSuperclass`에 no-arg와 all-open을 함께 적용하므로 `allOpen` 블록을 따로 두지 않는다. 적용 여부는 테스트로 확인한다(`api/docs/TEST_PLAN.md`의 INF-03).

전체 버전과 출처는 [ARCHITECTURE.md의 버전표](../../api/docs/ARCHITECTURE.md#10-라이브러리-버전)에 있다.

## 버린 대안

- **Kotlin 2.5.0:** 최신이지만 Spring Boot 4.2.1이 관리하고 시험한 버전은 2.4.21이다. 직접 올리면 표준 라이브러리, 컴파일러 플러그인, 직렬화 모듈의 조합을 스스로 검증해야 하는데, 2.5.0에만 있는 기능이 필요하지 않다.
- **Java 25:** 추가 플러그인이 필요 없지만 `null` 구분과 값 객체를 언어로 강제하기 어렵다.
- **Gradle 9.9.4:** Kotlin 문서는 더 새 버전도 쓸 수 있지만 경고가 나거나 일부 기능이 동작하지 않을 수 있다고 안내한다. 9.9.4에만 있는 기능이 필요하지 않다.
- **PostgreSQL 19:** 최신이지만 Flyway의 검증 버전에 아직 없다.

## 감수할 단점

- JPA가 상속과 기본 생성자를 요구해 컴파일러 플러그인에 의존한다.
- Kotlin과 Gradle을 최신으로 올리려면 Spring Boot가 먼저 올라가야 한다.
