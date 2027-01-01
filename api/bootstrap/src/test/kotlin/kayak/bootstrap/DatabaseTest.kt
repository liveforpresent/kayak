package kayak.bootstrap

import com.zaxxer.hikari.HikariDataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import org.springframework.transaction.support.TransactionTemplate
import java.sql.SQLTransientConnectionException
import javax.sql.DataSource
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

@IntegrationTest
class DatabaseTest @Autowired constructor(
    private val jdbc: JdbcClient,
    private val transaction: TransactionTemplate,
    private val dataSource: DataSource,
) {
    @Test
    fun `마이그레이션이 적용되어 btree_gist가 설치된다`() {
        assertEquals(true, queryValue("SELECT success::text FROM flyway_schema_history WHERE version = '1'").toBoolean())
        assertEquals("1", queryValue("SELECT count(*)::text FROM pg_extension WHERE extname = 'btree_gist'"))
    }

    @Test
    fun `INF-01 격리 수준은 READ COMMITTED이고 잠금 대기는 3초다`() {
        transaction.executeWithoutResult {
            assertEquals("read committed", queryValue("SHOW transaction_isolation"))
            assertEquals("3s", queryValue("SHOW lock_timeout"))
        }
    }

    @Test
    fun `INF-01 compose와 같은 PostgreSQL 버전에서 실행된다`() {
        val version = queryValue("SHOW server_version")
        assertTrue(composePostgresImage().startsWith("postgres:$version-")) { "$version, ${composePostgresImage()}" }
    }

    @Test
    fun `INF-10 연결이 모자라면 4초쯤 기다린 뒤 실패한다`() {
        val pool = dataSource.unwrap(HikariDataSource::class.java)
        val held = mutableListOf<AutoCloseable>()
        try {
            repeat(pool.maximumPoolSize) { held += dataSource.connection }

            val waited = measureTime {
                assertThrows(SQLTransientConnectionException::class.java) { dataSource.connection.close() }
            }

            assertTrue(waited >= 3.9.seconds && waited < 6.seconds) { "기다린 시간: $waited" }
        } finally {
            held.forEach { it.close() }
        }
    }

    @Test
    fun `INF-10 연결을 기다리는 시간은 잠금 대기 제한보다 1초 길다`() {
        val pool = dataSource.unwrap(HikariDataSource::class.java)
        val lockTimeout = queryValue("SELECT setting FROM pg_settings WHERE name = 'lock_timeout'").toLong()

        assertEquals(lockTimeout + 1000, pool.connectionTimeout)
    }

    @Test
    fun `INF-10 연결을 검사하는 시간은 연결을 기다리는 시간보다 짧다`() {
        val pool = dataSource.unwrap(HikariDataSource::class.java)

        assertTrue(pool.validationTimeout < pool.connectionTimeout) { "${pool.validationTimeout}, ${pool.connectionTimeout}" }
    }

    @Test
    fun `INF-11 쿼리 시간 제한은 모든 연결에서 5초이고 잠금 대기 제한보다 길다`() {
        val held = List(dataSource.unwrap(HikariDataSource::class.java).maximumPoolSize) { dataSource.connection }
        val timeouts = try {
            held.map { connection -> JdbcClient.create(SingleConnectionDataSource(connection, true)) }
                .map { client -> listOf("statement_timeout", "lock_timeout").map { client.settingInMillis(it) } }
        } finally {
            held.forEach { it.close() }
        }

        assertEquals(setOf(listOf(5000L, 3000L)), timeouts.toSet())
    }

    private fun JdbcClient.settingInMillis(name: String): Long =
        sql("SELECT setting FROM pg_settings WHERE name = :name").param("name", name).query(Long::class.java).single()

    private fun queryValue(sql: String): String = jdbc.sql(sql).query(String::class.java).single()
}
