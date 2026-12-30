package kayak.bootstrap.booking

import com.jayway.jsonpath.JsonPath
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
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID

/** 관리자의 승인과 거절. member1이 예약자이고 admin1이 처리한다. */
@IntegrationTest
class ProcessBookingTest(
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

    @Test
    fun `BR-25 BR-40 INF-02 INF-06 승인하면 확정되고 처리자를 이력에 남긴다`() {
        val id = pending()

        lateinit var response: ApiResponse
        val statements = sql.record { response = admin.approve(id) }

        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("id" to id.toString(), "status" to "CONFIRMED", "version" to 1), response.json)
        assertEquals("CONFIRMED" to 1L, stored(id))
        assertEquals(listOf(history(id, "APPROVE", null, "CONFIRMED")), histories())
        assertEquals("CONFIRMED" to null, resultSeenByBooker())

        val locks = statements.filter { " for " in it }
        assertEquals(listOf("place", "booking"), locks.map { Regex(" from (\\w+) ").find(it)!!.groupValues[1] })
        locks.forEach { assertTrue(" for no key update" in it) { it } }
        assertEquals(1, statements.count { it.startsWith("update booking ") }) { statements.joinToString("\n") }
        assertEquals(0, statements.count { it.startsWith("insert into booking ") })
    }

    @Test
    fun `BR-26 BR-40 거절하면 시간대가 비고 예약자가 사유를 본다`() {
        val id = pending()

        val response = admin.reject(id, reason = "  전사 행사와 겹침 ")

        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("id" to id.toString(), "status" to "REJECTED", "version" to 1), response.json)
        assertEquals("REJECTED" to 1L, stored(id))
        assertEquals(listOf(history(id, "REJECT", "전사 행사와 겹침", "REJECTED")), histories())
        assertEquals("REJECTED" to "전사 행사와 겹침", resultSeenByBooker())

        val other = ApiClient(port).apply { login("member2") }
        assertEquals(201, other.book("RM-102", "10:00~11:00").status)
    }

    @Test
    fun `BR-25 BR-26 BR-27 TC-16 시작 시각 정각부터 승인도 거절도 할 수 없다`() {
        val first = pending()
        val second = scenario.addBooking("T-1".also { scenario.addPlace(it) }, "member2", "10:00~11:00", "PENDING")
        val late = scenario.addBooking("RM-102", "member2", "09:00~10:00", "PENDING")

        clock.stopAt("2027-01-05T09:59:59.999999999")
        assertEquals("INVALID_BOOKING_STATUS", admin.approve(late).code)
        assertEquals("INVALID_BOOKING_STATUS", admin.reject(late).code)
        assertEquals("PENDING" to 0L, stored(late))
        assertEquals(200, admin.approve(first).status)

        clock.stopAt("2027-01-05T10:00:00")
        assertEquals(409, admin.approve(second).status)
        assertEquals("INVALID_BOOKING_STATUS", admin.approve(second).code)
        assertEquals("INVALID_BOOKING_STATUS", admin.reject(second).code)
        assertEquals("PENDING" to 0L, stored(second))
    }

    @ParameterizedTest
    @ValueSource(strings = ["CONFIRMED", "REJECTED", "CANCELLED", "EXPIRED"])
    fun `BR-25 BR-26 승인 대기가 아닌 예약은 처리할 수 없다`(status: String) {
        val id = pending(status)

        assertEquals("INVALID_BOOKING_STATUS", admin.approve(id).code)
        assertEquals("INVALID_BOOKING_STATUS", admin.reject(id).code)
        assertUnchanged(id, status)
    }

    @Test
    fun `BR-24 BR-26 본인 예약은 승인도 거절도 할 수 없고 다른 관리자는 할 수 있다`() {
        val id = scenario.addBooking("RM-102", "admin1", "10:00~11:00", "PENDING")

        for (response in listOf(admin.approve(id), admin.reject(id))) {
            assertEquals(403, response.status)
            assertEquals("OWN_BOOKING_NOT_ALLOWED", response.code)
        }
        assertUnchanged(id, "PENDING")
        assertEquals(200, ApiClient(port).apply { login("admin2") }.approve(id).status)
    }

    @Test
    fun `BR-42 본 뒤로 바뀐 예약은 처리할 수 없다`() {
        val id = pending()
        jdbc.sql("UPDATE booking SET title = '바뀐 제목', version = 1").update()

        for (response in listOf(admin.approve(id, 0), admin.reject(id, 0), admin.approve(id, 2))) {
            assertEquals(409, response.status)
            assertEquals("VERSION_MISMATCH", response.code)
        }
        assertEquals("PENDING" to 1L, stored(id))
        assertEquals(200, admin.approve(id, 1).status)
    }

    @Test
    fun `BR-26 BR-37 점검 중이면 승인은 할 수 없고 거절은 할 수 있다`() {
        scenario.addPlace("T-1")
        val id = scenario.addBooking("T-1", "member1", "10:00~11:00", "PENDING")
        jdbc.sql("UPDATE place SET status = 'MAINTENANCE' WHERE id = 'T-1'").update()

        val approval = admin.approve(id)
        assertEquals(422, approval.status)
        assertEquals("PLACE_IN_MAINTENANCE", approval.code)
        assertUnchanged(id, "PENDING")
        assertEquals(200, admin.reject(id).status)
    }

    @Test
    fun `BR-09 BR-25 신청한 뒤 줄어든 정원과 최대 시간은 다시 검사하지 않는다`() {
        scenario.addPlace("T-1")
        val id = scenario.addBooking("T-1", "member1", "10:00~12:00", "PENDING")
        jdbc.sql(
            "UPDATE place SET capacity = 1, max_booking_minutes = 30, open_minute = 0, close_minute = 60 WHERE id = 'T-1'",
        ).update()

        assertEquals(200, admin.approve(id).status)
    }

    @Test
    fun `BR-24 BR-25 BR-26 BR-42 여러 이유로 실패하면 형식, 역할, 존재, 본인, 버전, 상태, 점검 순으로 알린다`() {
        scenario.addPlace("T-1")
        jdbc.sql("UPDATE place SET status = 'MAINTENANCE' WHERE id = 'T-1'").update()
        val own = scenario.addBooking("T-1", "admin1", "10:00~11:00", "CANCELLED")
        val cancelled = scenario.addBooking("T-1", "member1", "10:00~11:00", "CANCELLED")
        val none = UUID(0, 1)

        assertEquals("INVALID_REQUEST", booker.reject(none, reason = " ").code)
        assertEquals("ADMIN_REQUIRED", booker.reject(none).code)
        assertEquals("ADMIN_REQUIRED", booker.approve(none).code)
        assertEquals("BOOKING_NOT_FOUND", admin.approve(none).code)
        assertEquals(404, admin.reject(none).status)
        assertEquals("OWN_BOOKING_NOT_ALLOWED", admin.approve(own, 9).code)
        assertEquals("OWN_BOOKING_NOT_ALLOWED", admin.reject(own, 9).code)
        assertEquals("VERSION_MISMATCH", admin.approve(cancelled, 9).code)
        assertEquals("VERSION_MISMATCH", admin.reject(cancelled, 9).code)
        assertEquals("INVALID_BOOKING_STATUS", admin.approve(cancelled).code)
    }

    @Test
    fun `BR-01 BR-25 BR-26 TC-27 로그인하지 않으면 401, 구성원이면 403이고 저장하지 않는다`() {
        val id = pending()

        val anonymous = ApiClient(port)
        assertEquals(listOf(401, 401), listOf(anonymous.approve(id), anonymous.reject(id)).map { it.status })
        for (loginId in listOf("member1", "member2")) {
            val member = ApiClient(port).apply { login(loginId) }
            assertEquals(listOf(403, 403), listOf(member.approve(id), member.reject(id)).map { it.status })
        }
        assertUnchanged(id, "PENDING")
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "approve|{}", "approve|{\"expectedVersion\":null}", "approve|{\"expectedVersion\":\"0\"}", "approve|",
            "reject|{\"expectedVersion\":0}", "reject|{\"reason\":\"사유\"}", "reject|{\"expectedVersion\":0,\"reason\":\" \"}",
            "reject|{\"expectedVersion\":0,\"reason\":\"가\\u0000나\"}",
        ],
    )
    fun `BR-26 BR-42 버전이나 사유가 없거나 틀리면 400이다`(action: String, json: String?) {
        val id = pending()

        val response = admin.postJson("/api/admin/bookings/$id/$action", json.orEmpty())

        assertEquals(400, response.status) { response.body }
        assertEquals("INVALID_REQUEST", response.code)
        assertUnchanged(id, "PENDING")
    }

    @Test
    fun `BR-26 사유는 1000자까지 쓸 수 있다`() {
        val id = pending()

        assertEquals("INVALID_REQUEST", admin.reject(id, reason = "가".repeat(1001)).code)
        assertEquals(200, admin.reject(id, reason = "가".repeat(1000)).status)
    }

    @ParameterizedTest
    @ValueSource(strings = ["1", "1-1-1-1-1", "RM-101", "01a2c30683c275cfa8a8238a8a2b560b"])
    fun `예약 ID의 형식이 틀리면 400이다`(id: String) {
        val response = admin.postJson("/api/admin/bookings/$id/approve", """{"expectedVersion":0}""")

        assertEquals(400, response.status) { response.body }
        assertEquals("INVALID_REQUEST", response.code)
    }

    private fun pending(status: String = "PENDING"): UUID =
        scenario.addBooking("RM-102", "member1", "10:00~11:00", status)

    private fun stored(id: UUID): Pair<Any?, Any?> = scenario.booking(id).let { it["status"] to it["version"] }

    private fun assertUnchanged(id: UUID, status: String) {
        assertEquals(status to 0L, stored(id))
        assertEquals(0, histories().size)
    }

    private fun histories(): List<Map<String, Any?>> = jdbc.sql(
        """
        SELECT h.booking_id, m.login_id, h.action, h.reason, h.before::text AS before, h.after::text AS after,
               to_char(h.occurred_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI:SS') AS at
        FROM booking_history h LEFT JOIN member m ON m.id = h.actor_id
        """,
    ).query().listOfRows()

    private fun history(id: UUID, action: String, reason: String?, after: String): Map<String, Any?> = mapOf(
        "booking_id" to id, "login_id" to "admin1", "action" to action, "reason" to reason,
        "before" to """{"status": "PENDING"}""", "after" to """{"status": "$after"}""", "at" to "2027-01-04 09:00:00",
    )

    private fun resultSeenByBooker(): Pair<Any?, Any?> {
        val booking: Map<String, Any?> = JsonPath.read(booker.get("/api/bookings/me").body, "$.bookings[0]")
        return booking["status"] to booking.getValue("reason")
    }
}

fun ApiClient.approve(id: UUID, expectedVersion: Long = 0): ApiResponse =
    postJson("/api/admin/bookings/$id/approve", """{"expectedVersion":$expectedVersion}""")

fun ApiClient.reject(id: UUID, expectedVersion: Long = 0, reason: String = "전사 행사와 겹침"): ApiResponse =
    postJson("/api/admin/bookings/$id/reject", """{"expectedVersion":$expectedVersion,"reason":"$reason"}""")
