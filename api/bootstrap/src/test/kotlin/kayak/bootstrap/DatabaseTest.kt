package kayak.bootstrap

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.support.TransactionTemplate

@IntegrationTest
class DatabaseTest @Autowired constructor(
    private val jdbc: JdbcClient,
    private val transaction: TransactionTemplate,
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

    private fun queryValue(sql: String): String = jdbc.sql(sql).query(String::class.java).single()
}
