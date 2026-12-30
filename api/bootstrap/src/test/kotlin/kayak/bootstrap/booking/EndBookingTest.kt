package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.SqlRecorder
import kayak.bootstrap.TestClock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID

/** 취소. member1이 예약자이고 admin1이 처리한다. */
@IntegrationTest
class EndBookingTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
    private val sql: SqlRecorder,
) {
    private val booker = ApiClient(port)
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        booker.login("member1")
        admin.login("admin1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @ParameterizedTest
    @CsvSource("RM-102, PENDING", "RM-101, CONFIRMED")
    fun `BR-34 BR-40 INF-02 INF-06 예약자가 취소하면 시간대가 바로 빈다`(placeId: String, status: String) {
        val id = scenario.addBooking(placeId, "member1", "10:00~11:00", status)

        lateinit var response: ApiResponse
        val statements = sql.record { response = booker.cancel(id) }

        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("id" to id.toString(), "status" to "CANCELLED", "version" to 1), response.json)
        assertEquals("CANCELLED" to 1L, stored(id))
        assertEquals(listOf(history(id, "member1", "CANCEL", null, "status", status to "CANCELLED")), histories())
        assertEquals(201, member2().book(placeId, "10:00~11:00").status)

        val locks = statements.filter { " for " in it }
        assertEquals(listOf("booking"), locks.map { Regex(" from (\\w+) ").find(it)!!.groupValues[1] })
        assertTrue(" for no key update" in locks.single()) { locks.single() }
        assertEquals(1, statements.count { it.startsWith("update booking ") }) { statements.joinToString("\n") }
    }

    @Test
    fun `BR-36 BR-40 관리자가 취소하면 시간대가 비고 사유를 이력에 남긴다`() {
        val id = confirmed()

        val response = admin.cancelByAdmin(id, reason = " 긴급 점검\\n")

        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("id" to id.toString(), "status" to "CANCELLED", "version" to 1), response.json)
        assertEquals("CANCELLED" to 1L, stored(id))
        assertEquals(listOf(history(id, "admin1", "CANCEL", "긴급 점검", "status", "CONFIRMED" to "CANCELLED")), histories())
        assertEquals(201, member2().book("RM-101", "10:00~11:00").status)
    }

    @Test
    fun `BR-27 BR-36 TC-16 관리자는 승인 대기를 취소할 수 없고 시작 시각이 지나면 예약자도 할 수 없다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        assertEquals("INVALID_BOOKING_STATUS", admin.cancelByAdmin(id).code)

        clock.stopAt("2027-01-05T10:00:00")
        assertEquals("INVALID_BOOKING_STATUS", booker.cancel(id).code)
        assertUnchanged(id, "PENDING")
    }

    @Test
    fun `BR-02 BR-34 TC-27 관리자도 본인 예약을 취소한다`() {
        val id = scenario.addBooking("RM-301", "admin1", "10:00~12:00")

        assertEquals(200, admin.cancel(id).status)
    }

    private fun member2() = ApiClient(port).apply { login("member2") }

    private fun confirmed(): UUID = scenario.addBooking("RM-101", "member1", "10:00~12:00")

    private fun stored(id: UUID): Pair<Any?, Any?> = scenario.booking(id).let { it["status"] to it["version"] }

    private fun assertUnchanged(id: UUID, status: String = "CONFIRMED", version: Long = 0) {
        assertEquals(status to version, stored(id))
        assertEquals(scenario.booking(id)["original_end_at"], scenario.booking(id)["end_at"])
        assertEquals(0, histories().size)
    }

    private fun histories(): List<Map<String, Any?>> = jdbc.sql(
        """
        SELECT h.booking_id, m.login_id, h.action, h.reason, h.before::text AS before, h.after::text AS after,
               to_char(h.occurred_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI:SS') AS at
        FROM booking_history h LEFT JOIN member m ON m.id = h.actor_id
        """,
    ).query().listOfRows()

    private fun history(
        id: UUID,
        loginId: String,
        action: String,
        reason: String?,
        name: String,
        change: Pair<String, String>,
        at: String = "2027-01-04 09:00:00",
    ): Map<String, Any?> = mapOf(
        "booking_id" to id, "login_id" to loginId, "action" to action, "reason" to reason,
        "before" to """{"$name": "${change.first}"}""", "after" to """{"$name": "${change.second}"}""", "at" to at,
    )
}

fun ApiClient.cancel(id: UUID): ApiResponse = postJson("/api/bookings/$id/cancel", "")

fun ApiClient.cancelByAdmin(id: UUID, expectedVersion: Long = 0, reason: String = "긴급 점검"): ApiResponse =
    postJson("/api/admin/bookings/$id/cancel", """{"expectedVersion":$expectedVersion,"reason":"$reason"}""")
