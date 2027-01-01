package kayak.bootstrap.error

import com.zaxxer.hikari.HikariDataSource
import jakarta.persistence.EntityManager
import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.support.TransactionTemplate
import javax.sql.DataSource

/** DB를 잠시 쓸 수 없을 때의 응답. 실제로 나는 예외가 겹겹이 싸여 오므로 실제 DB로 확인한다. 저장하다 취소된 경우는 TC-17이 확인한다. */
@IntegrationTest
class DatabaseUnavailableTest(
    @LocalServerPort port: Int,
    private val dataSource: DataSource,
    private val jdbc: JdbcClient,
    private val entityManager: EntityManager,
    private val transaction: TransactionTemplate,
) {
    private val client = ApiClient(port)
    private val anonymous = ApiClient(port)

    @Test
    fun `INF-10 연결이 모자라면 조회와 로그인이 503이고 연결이 돌아오면 다시 성공한다`() {
        client.login("member1")
        anonymous.get("/api/health")
        val held = List(dataSource.unwrap(HikariDataSource::class.java).maximumPoolSize) { dataSource.connection }
        val responses = try {
            listOf(client.get("/api/places"), anonymous.login("member2"))
        } finally {
            held.forEach { it.close() }
        }

        responses.forEach(::assertTemporarilyUnavailable)
        assertEquals(200, client.get("/api/places").status)
        assertEquals(204, anonymous.login("member2").status)
    }

    @Test
    fun `INF-11 시간을 넘겨 취소된 쿼리는 JDBC와 JPA 모두 503이다`() {
        val queries = listOf<() -> Unit>(
            { jdbc.sql(SLOW_QUERY).query(Int::class.java).single() },
            { entityManager.createNativeQuery(SLOW_QUERY).singleResult },
        )

        for (query in queries) {
            val exception = assertThrows(Exception::class.java) {
                transaction.executeWithoutResult {
                    jdbc.sql("SET LOCAL statement_timeout = '100ms'").update()
                    query()
                }
            }
            assertEquals(503, ApiExceptionHandler().handleOther(exception).status) { exception.toString() }
        }
    }

    private fun assertTemporarilyUnavailable(response: ApiResponse) {
        assertEquals(503, response.status, response.body)
        assertEquals("TEMPORARILY_UNAVAILABLE", response.code)
    }

    private companion object {
        const val SLOW_QUERY = "SELECT 1 FROM pg_sleep(5)"
    }
}
