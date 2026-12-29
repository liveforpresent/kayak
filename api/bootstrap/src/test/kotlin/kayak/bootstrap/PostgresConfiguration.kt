package kayak.bootstrap

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.File

@TestConfiguration(proxyBeanMethods = false)
class PostgresConfiguration {
    @Bean
    @ServiceConnection
    fun postgres(): PostgreSQLContainer = PostgreSQLContainer(composePostgresImage())
}

/** compose와 테스트가 다른 버전을 쓰지 않도록 이미지 태그를 compose.yaml에서 읽는다(INF-01). */
fun composePostgresImage(): String {
    val images = Regex("""\bpostgres:[\w.-]+""")
        .findAll(File(System.getProperty("kayak.compose-file")).readText())
        .map { it.value }
        .toSet()
    return checkNotNull(images.singleOrNull()) { "compose.yaml의 PostgreSQL 이미지는 하나여야 한다: $images" }
}
