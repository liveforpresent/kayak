package kayak.bootstrap

import org.junit.jupiter.api.Tag
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import

/** 실제 PostgreSQL을 쓰는 통합 테스트. Docker가 필요하다. */
@Target(AnnotationTarget.CLASS)
@Tag("db")
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresConfiguration::class)
annotation class IntegrationTest
