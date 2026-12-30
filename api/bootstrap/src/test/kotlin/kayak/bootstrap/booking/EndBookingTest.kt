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
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID

/** 취소, 조기 반납, 조기 종료. member1이 예약자이고 admin1이 처리한다. */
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

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `BR-12 BR-35 BR-36 BR-40 TC-36 일찍 끝내면 비운 시간을 바로 예약할 수 있다`(byAdmin: Boolean) {
        val id = confirmed()
        clock.stopAt("2027-01-05T10:40:00")

        val response = if (byAdmin) admin.endEarly(id) else booker.returnEarly(id)

        assertEquals(200, response.status) { response.body }
        val expected = mapOf(
            "id" to id.toString(), "status" to "IN_USE", "endAt" to "2027-01-05T11:00:00+09:00", "version" to 1,
        )
        assertEquals(expected, response.json)
        assertEquals("CONFIRMED" to 1L, stored(id))
        val times = scenario.booking(id).let { listOf(it["end_at"], it["original_end_at"]) }
        assertEquals(listOf(instant("11:00"), instant("12:00")), times.map { (it as java.sql.Timestamp).toInstant() })
        val (actor, action, reason) = if (byAdmin) listOf("admin1", "END_EARLY", "긴급 점검") else listOf("member1", "RETURN_EARLY", null)
        val change = "2027-01-05T03:00:00Z" to "2027-01-05T02:00:00Z"
        assertEquals(listOf(history(id, actor!!, action!!, reason, "endAt", change, "2027-01-05 10:40:00")), histories())

        assertEquals("PLACE_TIME_OVERLAP", member2().book("RM-101", "10:30~11:30").code)
        clock.stopAt("2027-01-05T11:00:00")
        assertEquals(201, member2().book("RM-101", "11:00~12:00").status)
    }

    @Test
    fun `BR-35 BR-39 30분 경계에 반납하면 그 시각에 바로 끝난다`() {
        val id = confirmed()
        clock.stopAt("2027-01-05T11:00:00.400")

        val response = booker.returnEarly(id)

        assertEquals("2027-01-05T11:00:00+09:00", response.json["endAt"])
        assertEquals("ENDED", response.json["status"])
        assertEquals("INVALID_BOOKING_STATUS", booker.returnEarly(id).code)
    }

    @Test
    fun `BR-35 BR-36 종료 시각이 달라지지 않으면 422이고 저장하지 않는다`() {
        val id = confirmed()
        clock.stopAt("2027-01-05T11:35:00")

        for (response in listOf(booker.returnEarly(id), admin.endEarly(id))) {
            assertEquals(422, response.status) { response.body }
            assertEquals("END_TIME_UNCHANGED", response.code)
        }
        assertUnchanged(id)
    }

    @Test
    fun `BR-10 BR-34 BR-35 BR-36 시작 시각 정각부터 취소 대신 조기 반납과 조기 종료를 쓴다`() {
        val id = confirmed()
        clock.stopAt("2027-01-05T09:59:59.999999999")
        assertEquals("INVALID_BOOKING_STATUS", booker.returnEarly(id).code)
        assertEquals("INVALID_BOOKING_STATUS", admin.endEarly(id).code)

        clock.stopAt("2027-01-05T10:00:00")
        assertEquals(409, booker.cancel(id).status)
        assertEquals("INVALID_BOOKING_STATUS", booker.cancel(id).code)
        assertEquals("INVALID_BOOKING_STATUS", admin.cancelByAdmin(id).code)
        assertUnchanged(id)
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
    fun `BR-34 BR-35 BR-36 점검 중이어도 할 수 있다`() {
        scenario.addPlace("T-1")
        fun add(date: String) = scenario.addBooking("T-1", "member1", "2027-01-${date}T10:00~2027-01-${date}T12:00")
        val (today, tomorrow, later, latest) = listOf("05", "06", "07", "08").map { add(it) }
        jdbc.sql("UPDATE place SET status = 'MAINTENANCE' WHERE id = 'T-1'").update()

        assertEquals(200, booker.cancel(later).status)
        assertEquals(200, admin.cancelByAdmin(latest).status)
        clock.stopAt("2027-01-05T10:40:00")
        assertEquals(200, booker.returnEarly(today).status)
        clock.stopAt("2027-01-06T10:40:00")
        assertEquals(200, admin.endEarly(tomorrow).status)
    }

    @Test
    fun `BR-42 관리자는 본 뒤로 바뀐 예약을 처리할 수 없고 예약자는 할 수 있다`() {
        val id = confirmed()
        jdbc.sql("UPDATE booking SET title = '바뀐 제목', version = 1").update()

        assertEquals("VERSION_MISMATCH", admin.cancelByAdmin(id, 0).code)
        clock.stopAt("2027-01-05T10:40:00")
        assertEquals("VERSION_MISMATCH", admin.endEarly(id, 0).code)
        assertUnchanged(id, version = 1)
        assertEquals(2, booker.returnEarly(id).json["version"])
    }

    @ParameterizedTest
    @CsvSource("PENDING, 09:00:00", "CONFIRMED, 09:00:00", "CONFIRMED, 10:40:00", "CANCELLED, 09:00:00", "EXPIRED, 10:40:00")
    fun `BR-04 BR-34 BR-35 BR-43 TC-27 TC-38 타인의 예약은 상태와 관계없이 같은 403이다`(status: String, now: String) {
        val id = scenario.addBooking("RM-102", "member1", "10:00~12:00", status)
        clock.stopAt("2027-01-05T$now")

        val expected = """{"detail":"예약자만 할 수 있습니다.","status":403,"title":"Forbidden","code":"NOT_BOOKER"}"""
        for (client in listOf(member2(), admin)) {
            assertEquals(listOf(expected, expected), listOf(client.cancel(id), client.returnEarly(id)).map { it.body })
        }
        assertUnchanged(id, status)
    }

    @Test
    fun `BR-01 BR-36 TC-27 관리자용 기능은 관리자가 타인의 예약에만 쓴다`() {
        val mine = confirmed()
        val admins = scenario.addBooking("RM-301", "admin1", "10:00~12:00")

        assertEquals(listOf(401, 401, 401, 401), ApiClient(port).let { listOf(it.cancel(mine), it.returnEarly(mine), it.cancelByAdmin(mine), it.endEarly(mine)) }.map { it.status })
        assertEquals(listOf<Any?>("ADMIN_REQUIRED", "ADMIN_REQUIRED"), listOf(booker.cancelByAdmin(mine), booker.endEarly(mine)).map { it.code })
        for (response in listOf(admin.cancelByAdmin(admins), admin.endEarly(admins))) {
            assertEquals(403, response.status)
            assertEquals("OWN_BOOKING_NOT_ALLOWED", response.code)
        }
        assertUnchanged(mine)
        assertUnchanged(admins)
        clock.stopAt("2027-01-05T10:40:00")
        assertEquals(200, admin.returnEarly(admins).status)
    }

    @Test
    fun `BR-02 BR-34 TC-27 관리자도 본인 예약을 취소한다`() {
        val id = scenario.addBooking("RM-301", "admin1", "10:00~12:00")

        assertEquals(200, admin.cancel(id).status)
    }

    @ParameterizedTest
    @ValueSource(strings = ["cancel", "end-early"])
    fun `BR-24 BR-36 BR-42 여러 이유로 실패하면 형식, 역할, 존재, 본인, 버전, 상태 순으로 알린다`(action: String) {
        val own = scenario.addBooking("RM-101", "admin1", "10:00~12:00", "CANCELLED")
        val cancelled = scenario.addBooking("RM-101", "member1", "10:00~12:00", "CANCELLED")
        fun code(client: ApiClient, id: UUID, version: Int = 0, reason: String = "사유") =
            client.postJson("/api/admin/bookings/$id/$action", """{"expectedVersion":$version,"reason":"$reason"}""").code

        assertEquals("INVALID_REQUEST", code(booker, NONE, reason = " "))
        assertEquals("ADMIN_REQUIRED", code(booker, NONE))
        assertEquals("BOOKING_NOT_FOUND", code(admin, NONE))
        assertEquals("OWN_BOOKING_NOT_ALLOWED", code(admin, own, 9))
        assertEquals("VERSION_MISMATCH", code(admin, cancelled, 9))
        assertEquals("INVALID_BOOKING_STATUS", code(admin, cancelled))
    }

    @ParameterizedTest
    @ValueSource(strings = ["{}", """{"expectedVersion":0}""", """{"reason":"사유"}""", """{"expectedVersion":0,"reason":""}"""])
    fun `BR-36 BR-42 관리자용 기능은 버전이나 사유가 없으면 400이다`(json: String) {
        val id = confirmed()

        for (action in listOf("cancel", "end-early")) {
            val response = admin.postJson("/api/admin/bookings/$id/$action", json)
            assertEquals(400, response.status) { response.body }
            assertEquals("INVALID_REQUEST", response.code)
        }
        assertUnchanged(id)
    }

    @ParameterizedTest
    @ValueSource(strings = ["cancel", "return-early"])
    fun `없는 예약 ID는 404, 형식이 틀린 예약 ID는 400이다`(action: String) {
        assertEquals("BOOKING_NOT_FOUND", booker.postJson("/api/bookings/$NONE/$action", "").code)
        assertEquals("INVALID_REQUEST", booker.postJson("/api/bookings/1/$action", "").code)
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

    private companion object {
        val NONE = UUID(0, 1)
    }
}

fun ApiClient.cancel(id: UUID): ApiResponse = postJson("/api/bookings/$id/cancel", "")

fun ApiClient.returnEarly(id: UUID): ApiResponse = postJson("/api/bookings/$id/return-early", "")

fun ApiClient.cancelByAdmin(id: UUID, expectedVersion: Long = 0, reason: String = "긴급 점검"): ApiResponse =
    postJson("/api/admin/bookings/$id/cancel", """{"expectedVersion":$expectedVersion,"reason":"$reason"}""")

fun ApiClient.endEarly(id: UUID, expectedVersion: Long = 0, reason: String = "긴급 점검"): ApiResponse =
    postJson("/api/admin/bookings/$id/end-early", """{"expectedVersion":$expectedVersion,"reason":"$reason"}""")
