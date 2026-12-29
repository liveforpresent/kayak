# api

공통 규칙은 루트 `CLAUDE.md`를 따른다. 구조는 `api/docs/ARCHITECTURE.md`, 결정 이유는 `docs/adr/`를 따른다.

- 스택: Kotlin 2.4.21, JDK 25, Spring Boot 4.2.1, Gradle 9.7.0, PostgreSQL 18.7, Flyway, Testcontainers, ArchUnit
- 모듈: `booking`(예약 규칙과 예약이 필요한 조회), `place`(장소 설정), `member`(계정, 역할, 인증), `common`(공통 오류 타입, ID 생성), `bootstrap`(실행, 공통 오류 처리, 통합 테스트)
- 모듈 의존은 booking → place → member, booking → member만 허용한다. 모든 모듈은 common을, bootstrap은 모든 모듈을 참조할 수 있다.
- 모듈 안은 adapter → application → domain 방향이다. 어댑터는 `internal`로 선언하고, 다른 애그리거트는 application을 거쳐 접근한다.
- 잠금은 예약자 → 장소 → 예약(ID순)으로 얻고, 현재 시각은 그 뒤에 한 번만 읽는다. 잠그기 전에 엔티티를 읽지 않는다.
- 용어의 이름은 `docs/DOMAIN_RULES.md`의 용어집을, 패키지와 클래스 이름, JPA 엔티티 변환, ID는 `api/docs/CODE_CONVENTIONS.md`를 따른다.
- Spring Boot 3 방식의 코드와 의존성을 쓰지 말고, 불확실하면 공식 문서와 마이그레이션 가이드를 확인한다.
  - 공식 문서: https://docs.spring.io/spring-boot/
  - 마이그레이션 가이드: https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
- 전체 테스트: `sh gradlew test`(Windows는 `.\gradlew.bat test`). `api`에서 실행하고 Docker가 필요하다. DB 테스트를 빼려면 `-PskipDbTests`를 붙인다.
- 이미지 빌드: 저장소 루트에서 `docker compose build`
- 새 패키지에 첫 클래스를 만들면 `ArchitectureTest.kt`의 임시 허용 목록에서 해당 번호를 지운다.
- DB 스키마는 Flyway 마이그레이션으로만 바꾼다.
- DB를 쓰는 테스트는 H2 같은 대체 DB가 아니라 Testcontainers의 PostgreSQL로 실행한다.
