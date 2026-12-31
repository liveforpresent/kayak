package kayak.bootstrap

import com.zaxxer.hikari.HikariDataSource
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.jdbc.core.simple.JdbcClient
import org.testcontainers.postgresql.PostgreSQLContainer

/**
 * 마이그레이션이 쓰는 연결의 설정. 다른 통합 테스트는 Testcontainers가 Flyway의 연결을 따로 만들어 주므로,
 * 여기서는 compose처럼 `spring.datasource`만 넘겨 application.yaml의 설정을 확인한다.
 */
@IntegrationTest
class MigrationSettingsTest(private val postgres: PostgreSQLContainer, private val mainJdbc: JdbcClient) {
    @BeforeEach
    fun createDatabase() {
        mainJdbc.sql("CREATE DATABASE $DATABASE").update()
    }

    @AfterEach
    fun dropDatabase() {
        mainJdbc.sql("DROP DATABASE $DATABASE WITH (FORCE)").update()
    }

    @Test
    fun `INF-11 마이그레이션에는 쿼리 시간 제한이 없고 앱의 연결에는 있다`() {
        ApplicationContextRunner()
            .withInitializer(ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration::class.java, FlywayAutoConfiguration::class.java))
            .withPropertyValues(
                "spring.datasource.url=${postgres.jdbcUrl.replace("/${postgres.databaseName}", "/$DATABASE")}",
                "spring.datasource.username=${postgres.username}",
                "db-password=${postgres.password}",
                "spring.flyway.locations=classpath:db/migration,classpath:migration-settings",
            )
            .run { context ->
                val pool = context.getBean(HikariDataSource::class.java)
                val migration = JdbcClient.create(pool).sql("SELECT * FROM migration_settings").query().singleRow()
                val held = List(pool.maximumPoolSize) { pool.connection }
                val app = try {
                    held.map { connection ->
                        connection.createStatement().use { statement ->
                            statement.executeQuery("SHOW statement_timeout").use { it.next(); it.getString(1) }
                        }
                    }
                } finally {
                    held.forEach { it.close() }
                }

                assertEquals(mapOf("statement_timeout" to "0", "lock_timeout" to "3s"), migration)
                assertEquals(setOf("5s"), app.toSet())
            }
    }

    private companion object {
        const val DATABASE = "migration_settings"
    }
}
