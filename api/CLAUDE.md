# api

공통 규칙은 루트 `CLAUDE.md`를 따른다. 아직 프로젝트를 생성하지 않았다.

- 스택: Kotlin 2.4.21, JDK 25, Spring Boot 4.2.1, Gradle 9.7.0, PostgreSQL, Flyway, Testcontainers
- Spring Boot 3 방식의 코드와 의존성을 쓰지 말고, 불확실하면 공식 문서와 마이그레이션 가이드를 확인한다.
  - 공식 문서: https://docs.spring.io/spring-boot/
  - 마이그레이션 가이드: https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
- DB 스키마는 Flyway 마이그레이션으로만 바꾼다.
- DB를 쓰는 테스트는 H2 같은 대체 DB가 아니라 Testcontainers의 PostgreSQL로 실행한다.
