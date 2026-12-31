package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.SqlRecorder
import kayak.bootstrap.TestClock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.simple.JdbcClient

@IntegrationTest
class CreateBookingTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val sql: SqlRecorder,
    private val jdbc: JdbcClient,
) {
    private val member1 = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        member1.login("member1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-23 승인이 필요 없는 장소는 바로 확정되고 응답과 저장된 내용이 같다`() {
        clock.stopAt("2027-01-04T09:00:00.900")
        val response = member1.book("RM-101", "10:00~11:00", "title" to "\" 주간 회의 \"")

        assertEquals(201, response.status)
        val expected = mapOf(
            "placeId" to "RM-101",
            "startAt" to "2027-01-05T10:00:00+09:00",
            "endAt" to "2027-01-05T11:00:00+09:00",
            "title" to "주간 회의",
            "purpose" to "진행 상황 공유",
            "attendeeCount" to 2,
            "status" to "CONFIRMED",
            "createdAt" to "2027-01-04T09:00:00.9+09:00",
            "version" to 0,
        )
        assertEquals(expected, response.json - "id")

        val stored = scenario.bookings().single()
        assertEquals(response.json["id"], stored["id"].toString())
        assertEquals("주간 회의", stored["title"])
        assertEquals("CONFIRMED", stored["status"])
        assertEquals(stored["end_at"], stored["original_end_at"])
        assertEquals("09:00:00.9", queryValue("SELECT to_char(created_at AT TIME ZONE 'Asia/Seoul', 'HH24:MI:SS.FF1') FROM booking"))
        assertEquals(0, historyCount())
    }

    @Test
    fun `BR-02 BR-23 승인 필요 장소는 관리자가 신청해도 승인 대기다`() {
        val admin = ApiClient(port).apply { login("admin1") }

        assertEquals("PENDING", member1.book("RM-102", "10:00~11:00").json["status"])
        assertEquals("PENDING", admin.book("RM-102", "11:00~12:00").json["status"])
        assertEquals("ATTENDEE_COUNT_OUT_OF_RANGE", admin.book("RM-101", "14:00~15:00", "attendeeCount" to "7").code)
    }

    @ParameterizedTest
    @ValueSource(strings = ["member1", "admin1"])
    fun `BR-01 TC-27 다른 사람의 이름을 보내도 로그인한 사용자의 예약이 된다`(loginId: String) {
        val other = queryValue("SELECT id::text FROM member WHERE login_id = 'member2'")
        val client = ApiClient(port).apply { login(loginId) }
        assertEquals(201, client.book("RM-101", "10:00~11:00", "bookerId" to "\"$other\"").status)

        assertEquals(loginId, queryValue("SELECT login_id FROM booking JOIN member m ON m.id = booker_id"))
    }

    @ParameterizedTest
    @CsvSource(
        "RM-999, 10:00~11:00, 2, 404, PLACE_NOT_FOUND",
        "RM-202, 2027-01-18T10:00~2027-01-18T11:00, 2, 422, PLACE_IN_MAINTENANCE",
        "RM-101, 10:15~11:00, 2, 422, INVALID_BOOKING_TIME",
        "RM-101, 11:00~10:00, 2, 422, INVALID_BOOKING_TIME",
        "RM-101, 2027-01-04T08:00~2027-01-04T09:00, 2, 422, START_TIME_PASSED",
        "RM-101, 2027-02-04T10:00~2027-02-04T11:00, 2, 422, BOOKING_WINDOW_EXCEEDED",
        "RM-101, 9999-12-31T10:00~9999-12-31T11:00, 2, 422, BOOKING_WINDOW_EXCEEDED",
        "RM-101, 07:30~08:30, 2, 422, OUTSIDE_OPERATING_HOURS",
        "RM-101, 10:00~12:30, 2, 422, MAX_DURATION_EXCEEDED",
        "RM-101, 10:00~11:00, 7, 422, ATTENDEE_COUNT_OUT_OF_RANGE",
        "RM-101, 10:00~11:00, 0, 422, ATTENDEE_COUNT_OUT_OF_RANGE",
    )
    fun `BR-11 BR-13 BR-15 BR-16 BR-18 BR-22 BR-37 규칙을 어기면 이유를 알리고 저장하지 않는다`(
        placeId: String,
        time: String,
        attendeeCount: String,
        status: Int,
        code: String,
    ) {
        val response = member1.book(placeId, time, "attendeeCount" to attendeeCount)

        assertEquals(status, response.status) { response.body }
        assertEquals(code, response.code)
        assertEquals(0, scenario.bookings().size)
    }

    @Test
    fun `BR-37 점검 중인 장소는 다른 규칙보다 먼저 알린다`() {
        assertEquals("PLACE_IN_MAINTENANCE", member1.book("RM-202", "10:15~10:20", "attendeeCount" to "99").code)
    }

    @Test
    fun `BR-14 TC-25 즉시 이용은 화면이 아니라 현재 설정으로 판단한다`() {
        clock.stopAt("2027-01-05T10:05:00")
        jdbc.sql("UPDATE place SET requires_approval = true WHERE id = 'RM-101'").update()
        assertEquals("START_TIME_PASSED", member1.book("RM-101", "10:00~11:00").code)
        assertEquals("PENDING", member1.book("RM-101", "14:00~15:00").json["status"])

        jdbc.sql("UPDATE place SET requires_approval = false WHERE id = 'RM-101'").update()
        val response = member1.book("RM-101", "10:00~11:00")
        assertEquals("IN_USE", response.json["status"])
        assertEquals("2027-01-05T10:00:00+09:00", response.json["startAt"])
        assertEquals("2027-01-05T10:05:00+09:00", response.json["createdAt"])
    }

    @Test
    fun `BR-10 TC-21 시간대가 다른 같은 시각은 똑같이 처리한다`() {
        val response = member1.book("RM-101", "10:00~11:00", "startAt" to "\"2027-01-05T01:00:00Z\"")

        assertEquals("2027-01-05T10:00:00+09:00", response.json["startAt"])
        assertEquals("INVALID_BOOKING_TIME", member1.book("RM-101", "14:00~15:00", "startAt" to "\"2027-01-05T14:00:30+09:00\"").code)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "startAt|\"2027-01-05T10:00:00\"", "startAt|\"2027-01-05T24:00:00+09:00\"", "startAt|\"2027-01-05\"",
            "startAt|1799110800", "startAt|\"1799110800\"", "startAt|null", "startAt|''", "endAt|\"내일\"",
            "endAt|\"+10000-01-05T10:00:00+09:00\"", "attendeeCount|6.5", "attendeeCount|\"6\"", "attendeeCount|null",
            "attendeeCount|99999999999", "attendeeCount|''", "placeId|\"\"", "placeId|\"RM\\u0000\"", "placeId|''",
            "title|\" \"", "title|null", "title|''", "title|123", "title|1.5", "title|true", "purpose|\"\\t\"", "purpose|\"가\\u0000나\"",
        ],
    )
    fun `BR-23 TC-21 TC-29 형식이 틀렸거나 필수값이 비었으면 400이다`(field: String, value: String) {
        val response = member1.book("RM-101", "10:00~11:00", field to value.ifEmpty { null })

        assertEquals(400, response.status) { response.body }
        assertEquals("INVALID_REQUEST", response.code)
        assertEquals(0, scenario.bookings().size)
    }

    @Test
    fun `BR-23 제목이 100자를 넘으면 400이다`() {
        assertEquals("INVALID_REQUEST", member1.book("RM-101", "10:00~11:00", "title" to "\"${"가".repeat(101)}\"").code)
        assertEquals(201, member1.book("RM-101", "10:00~11:00", "title" to "\"${"가".repeat(100)}\"").status)
    }

    @Test
    fun `INF-05 CSRF 토큰이 없으면 신청을 거절한다`() {
        val response = member1.postJson("/api/bookings", bookingJson("RM-101", "10:00~11:00"), csrfToken = null)

        assertEquals(403, response.status)
        assertEquals("CSRF_TOKEN_INVALID", response.code)
    }

    @Test
    fun `BR-04 BR-12 TC-28 겹침 응답에서 상대 예약의 상태와 내용을 알 수 없다`() {
        val responses = listOf("PENDING", "CONFIRMED").map { status ->
            scenario.clean()
            scenario.start()
            scenario.addBooking("RM-102", "member2", "10:00~11:00", status)
            member1.book("RM-102", "10:30~11:30")
        }

        assertEquals(409, responses.first().status)
        assertEquals("PLACE_TIME_OVERLAP", responses.first().code)
        assertEquals(1, responses.map { it.body }.toSet().size)
        assertFalse("비밀" in responses.first().body)
        assertEquals(setOf("detail", "status", "title", "code"), responses.first().json.keys)
    }

    @Test
    fun `BR-12 BR-21 TC-40 저장된 신청을 다시 보내면 본인 예약이 있다고 알린다`() {
        assertEquals(201, member1.book("RM-101", "10:00~11:00").status)

        val again = member1.book("RM-101", "10:00~11:00")

        val expected = mapOf(
            "title" to "Conflict", "status" to 409, "code" to "BOOKER_TIME_OVERLAP",
            "detail" to "같은 시간에 내 예약이 이미 있습니다. '내 예약'에서 확인해 주세요.",
        )
        assertEquals(expected, again.json)
        assertEquals(1, scenario.bookings().size)
        val member2 = ApiClient(port).apply { login("member2") }
        assertEquals("PLACE_TIME_OVERLAP", member2.book("RM-101", "10:00~11:00").code)
    }

    @Test
    fun `BR-12 BR-17 BR-21 TC-06 전날 시작한 예약과도 비교한다`() {
        scenario.addPlace("T-24")
        val overnight = "2027-01-05T23:00~2027-01-06T01:00"
        val next = "2027-01-06T00:30~2027-01-06T01:30"
        scenario.addBooking("RM-301", "member2", overnight)
        assertEquals("PLACE_TIME_OVERLAP", member1.book("RM-301", next).code)

        val member2 = ApiClient(port).apply { login("member2") }
        assertEquals("BOOKER_TIME_OVERLAP", member2.book("T-24", next).code)
    }

    @Test
    fun `BR-20 TC-06 TC-24 이어진 예약을 모두 찾아 합산한다`() {
        listOf("10:00~10:30", "10:30~11:00", "11:00~11:30").forEach { scenario.addBooking("RM-101", "member1", it) }
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member1.book("RM-101", "11:30~12:30").code)
        assertEquals(201, member1.book("RM-101", "11:30~12:00").status)

        scenario.addPlace("T-24")
        scenario.addBooking("T-24", "member1", "2027-01-05T18:00~2027-01-06T00:00")
        val afterMidnight = member1.book("T-24", "2027-01-06T00:00~2027-01-06T03:00")
        assertEquals(422, afterMidnight.status)
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", afterMidnight.code)
    }

    @Test
    fun `BR-20 합산할 예약이 최대 시간만큼 떨어진 곳에서 시작해도 찾는다`() {
        scenario.addBooking("RM-101", "member1", "10:00~12:00")
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member1.book("RM-101", "12:00~12:30").code)
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member1.book("RM-101", "09:30~10:00").code)
        assertEquals(201, member1.book("RM-101", "12:30~13:00").status)
    }

    @Test
    fun `BR-20 앞뒤로 최대 시간만큼 떨어진 곳에 닿는 예약은 끊기면 빼고 이어지면 합산한다`() {
        scenario.addPlace("T-20", maxBookingMinutes = 60)
        listOf("08:00~09:00", "12:00~13:00").forEach { scenario.addBooking("T-20", "member1", it) }
        assertEquals(201, member1.book("T-20", "10:00~11:00").status)

        listOf("15:00~16:00", "16:00~17:00").forEach { scenario.addBooking("T-20", "member1", it) }
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member1.book("T-20", "17:00~17:30").code)
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member1.book("T-20", "14:30~15:00").code)

        // 최대 시간을 줄이기 전에 만든 예약은 지금의 최대 시간보다 길 수 있다.
        scenario.addBooking("T-20", "member1", "19:00~21:00")
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member1.book("T-20", "21:00~21:30").code)
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member1.book("T-20", "18:30~19:00").code)
    }

    @ParameterizedTest
    @CsvSource("RM-102, member2", "RM-101, member1")
    fun `BR-27 BR-40 TC-13 INF-06 시작 시각이 지난 승인 대기를 먼저 만료하고 새 예약을 저장한다`(placeId: String, loginId: String) {
        val expired = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-05T10:05:00")
        val client = ApiClient(port).apply { login(loginId) }

        val statements = sql.record { assertEquals(201, client.book(placeId, "10:30~11:30").status) }

        val stored = scenario.booking(expired)
        assertEquals("EXPIRED", stored["status"])
        assertEquals(1L, stored["version"])
        val history = jdbc.sql(
            """
            SELECT booking_id, actor_id, action, reason, before::text AS before, after::text AS after, occurred_at::text AS at
            FROM booking_history
            """,
        ).query().singleRow()
        val expected = mapOf(
            "booking_id" to expired, "actor_id" to null, "action" to "EXPIRE", "reason" to null,
            "before" to """{"status": "PENDING"}""", "after" to """{"status": "EXPIRED"}""",
        )
        assertEquals(expected, history - "at")
        assertEquals(instant("10:00"), jdbc.sql("SELECT occurred_at FROM booking_history").query(java.time.OffsetDateTime::class.java).single().toInstant())

        val update = statements.indexOfFirst { it.startsWith("update booking ") }
        val inserts = statements.indices.filter { statements[it].startsWith("insert into booking ") }
        assertEquals(1, inserts.size) { statements.joinToString("\n") }
        assertTrue(update in 0..<inserts.single()) { statements.joinToString("\n") }
    }

    @Test
    fun `BR-27 신청이 거절되면 함께 저장하려던 만료도 되돌린다`() {
        val pending = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-05T10:05:00")

        assertEquals("ATTENDEE_COUNT_OUT_OF_RANGE", member1.book("RM-102", "10:30~11:30", "attendeeCount" to "21").code)
        assertEquals("PENDING", scenario.booking(pending)["status"])
        assertEquals(0, historyCount())
    }

    @Test
    fun `INF-02 예약자, 장소, 예약 순서로 for no key update로 잠근다`() {
        val statements = sql.record { member1.book("RM-101", "10:00~11:00") }
        val locks = statements.filter { " for " in it }

        val tables = locks.map { Regex(" from (\\w+) ").find(it)!!.groupValues[1] }
        assertEquals(listOf("member", "place", "booking"), tables) { locks.joinToString("\n") }
        locks.forEach { assertTrue(" for no key update" in it) { it } }
        assertTrue(Regex("order by \\w+\\.id for").containsMatchIn(locks.last())) { locks.last() }
        val insert = statements.indexOfFirst { it.startsWith("insert into booking ") }
        assertTrue(statements.indexOf(locks.last()) in 0..<insert) { statements.joinToString("\n") }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "end_at = start_at", "original_end_at = start_at", "attendee_count = 0", "status = 'IN_USE'",
            "place_id = 'RM-999'",
        ],
    )
    fun `BR-11 BR-22 BR-39 잘못된 예약은 DB도 거절한다`(change: String) {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        assertThrows(DataIntegrityViolationException::class.java) {
            jdbc.sql("UPDATE booking SET $change WHERE id = '$id'").update()
        }
    }

    private fun historyCount(): Int = jdbc.sql("SELECT count(*) FROM booking_history").query(Int::class.java).single()

    private fun queryValue(query: String): String = jdbc.sql(query).query(String::class.java).single()
}
