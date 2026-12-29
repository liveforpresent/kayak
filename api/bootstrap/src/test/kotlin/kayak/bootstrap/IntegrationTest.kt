package kayak.bootstrap

import org.junit.jupiter.api.Tag
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.TestConstructor

/** 실제 PostgreSQL과 서버로 실행하는 통합 테스트. Docker가 필요하다. */
@Target(AnnotationTarget.CLASS)
@Tag("db")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Import(PostgresConfiguration::class, TestAccountsConfiguration::class)
annotation class IntegrationTest
