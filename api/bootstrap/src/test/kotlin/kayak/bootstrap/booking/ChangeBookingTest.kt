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

/** member1이 예약자다. 저장된 예약의 제목, 목적, 인원은 [change]의 기본값과 같다. */
@IntegrationTest
class ChangeBookingTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
    private val sql: SqlRecorder,
) {
    private val booker = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        booker.login("member1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-29 BR-30 BR-31 BR-40 모든 항목을 바꾸고 바뀐 항목만 이력에 남긴다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-04T09:30:00")

        val response = booker.change(
            id, "RM-101", "14:00~15:30", "title" to "\" 새 제목 \"", "purpose" to "\"새 목적\"", "attendeeCount" to "5",
        )

        assertEquals(200, response.status) { response.body }
        val expected = mapOf(
            "id" to id.toString(), "placeId" to "RM-101",
            "startAt" to "2027-01-05T14:00:00+09:00", "endAt" to "2027-01-05T15:30:00+09:00",
            "title" to "새 제목", "purpose" to "새 목적", "attendeeCount" to 5,
            "status" to "CONFIRMED", "createdAt" to "2027-01-04T09:00:00+09:00", "version" to 1,
        )
        assertEquals(expected, response.json)
        val stored = scenario.booking(id)
        val columns = listOf("place_id", "title", "purpose", "attendee_count", "status", "version")
        assertEquals(listOf<Any?>("RM-101", "새 제목", "새 목적", 5, "CONFIRMED", 1L), columns.map { stored[it] })
        val times = listOf("start_at", "end_at", "original_end_at").map { (stored[it] as java.sql.Timestamp).toInstant() }
        assertEquals(listOf("14:00", "15:30", "15:30").map { instant(it) }, times)

        val before = mapOf(
            "placeId" to "RM-102", "startAt" to "2027-01-05T01:00:00Z", "endAt" to "2027-01-05T02:00:00Z",
            "title" to "비밀 제목", "purpose" to "비밀 목적", "attendeeCount" to 3, "status" to "PENDING",
        )
        val after = mapOf(
            "placeId" to "RM-101", "startAt" to "2027-01-05T05:00:00Z", "endAt" to "2027-01-05T06:30:00Z",
            "title" to "새 제목", "purpose" to "새 목적", "attendeeCount" to 5, "status" to "CONFIRMED",
        )
        val history = histories().single()
        assertEquals(before to after, history.before to history.after)
        assertEquals(listOf("member1", "CHANGE", null, "2027-01-04 09:30:00"), history.columns)
    }

    @Test
    fun `BR-30 BR-31 재승인이 필요한 변경은 원래 시간을 바로 비우고 새 시간을 선점한다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00")

        val response = booker.change(id, "RM-102", "14:00~15:00", CONFIRMED_REAPPROVAL)

        assertEquals("PENDING", response.json["status"]) { response.body }
        val member2 = member2()
        assertEquals("PLACE_TIME_OVERLAP", member2.book("RM-102", "14:30~15:30").code)
        assertEquals(201, member2.book("RM-102", "10:00~11:00").status)
        val history = histories().single()
        assertEquals(setOf("startAt", "endAt", "status"), history.before.keys)
        assertEquals(history.before.keys, history.after.keys)
    }

    @Test
    fun `BR-26 BR-31 변경한 예약이 거절되면 원래 시간으로 돌아가지 않고 끝난다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00")
        assertEquals(200, booker.change(id, "RM-102", "14:00~15:00", CONFIRMED_REAPPROVAL).status)

        val admin = ApiClient(port).apply { login("admin1") }
        assertEquals(200, admin.reject(id, expectedVersion = 1).status)

        val stored = scenario.booking(id)
        assertEquals("REJECTED" to instant("14:00"), stored["status"] to (stored["start_at"] as java.sql.Timestamp).toInstant())
        assertEquals(201, member2().book("RM-102", "10:00~11:00").status)
    }

    @Test
    fun `BR-42 값을 바꿨다가 되돌려도 이전 화면에서 보낸 승인은 실패한다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        listOf("5", "3").forEachIndexed { version, attendeeCount ->
            val changes = arrayOf("attendeeCount" to attendeeCount, "expectedVersion" to "$version")
            assertEquals(200, booker.change(id, "RM-102", "10:00~11:00", *changes).status)
        }

        val admin = ApiClient(port).apply { login("admin1") }
        assertEquals("VERSION_MISMATCH", admin.approve(id, expectedVersion = 0).code)
        assertEquals(200, admin.approve(id, expectedVersion = 2).status)
    }

    @Test
    fun `BR-30 BR-31 BR-42 화면을 연 뒤 승인 필요로 바뀐 장소는 안내를 확인해야 바꿀 수 있다`() {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        jdbc.sql("UPDATE place SET requires_approval = true WHERE id = 'RM-101'").update()

        for (confirmed in listOf("false", null)) {
            val response = booker.change(id, "RM-101", "14:00~15:00", "reapprovalConfirmed" to confirmed)
            assertEquals(409, response.status) { response.body }
            assertEquals("REAPPROVAL_NOT_CONFIRMED", response.code)
        }
        assertUnchanged(id, "10:00")
        assertEquals("PENDING", booker.change(id, "RM-101", "14:00~15:00", CONFIRMED_REAPPROVAL).json["status"])
    }

    @Test
    fun `BR-30 BR-31 TC-25 승인 대기에서 다시 승인 대기가 될 때는 안내 확인을 요구하지 않는다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        jdbc.sql("UPDATE place SET requires_approval = true WHERE id = 'RM-101'").update()

        val response = booker.change(id, "RM-101", "10:00~11:00")

        assertEquals(200, response.status) { response.body }
        assertEquals("PENDING", response.json["status"])
    }

    @Test
    fun `BR-28 BR-30 TC-10 다시 승인 대기가 되어도 처음 신청한 시각으로 정렬한다`() {
        scenario.addPlace("T-1")
        jdbc.sql("UPDATE place SET requires_approval = true WHERE id = 'T-1'").update()
        fun id(response: ApiResponse) = UUID.fromString(response.json["id"] as String)
        val first = id(booker.book("RM-102", "2027-01-05T10:00~2027-01-05T11:00"))
        val admin = ApiClient(port).apply { login("admin1") }
        assertEquals(200, admin.approve(first).status)
        clock.stopAt("2027-01-04T10:00:00")
        val second = id(member2().book("T-1", "2027-01-06T10:00~2027-01-06T11:00"))
        clock.stopAt("2027-01-04T11:00:00")
        val changed = booker.change(
            first, "RM-102", "2027-01-06T10:00~2027-01-06T11:00", "expectedVersion" to "1", CONFIRMED_REAPPROVAL,
        )
        assertEquals("PENDING", changed.json["status"]) { changed.body }

        val ids: List<String> = JsonPath.read(admin.get("/api/admin/bookings/pending").body, "$.bookings[*].id")
        assertEquals(listOf(first, second).map { it.toString() }, ids)
    }

    @ParameterizedTest
    @ValueSource(strings = ["ACTIVE", "MAINTENANCE"])
    fun `BR-29 BR-33 BR-38 TC-26 TC-29 값이 같으면 저장하지 않고 제목만 바꾸면 확정을 유지한다`(status: String) {
        scenario.addPlace("T-1")
        val id = scenario.addBooking("T-1", "member1", "10:00~11:00")
        jdbc.sql("UPDATE place SET requires_approval = true, status = '$status' WHERE id = 'T-1'").update()

        for (purpose in listOf("비밀 목적", " 비밀 목적\\n")) {
            val statements = sql.record {
                val same = booker.change(id, "T-1", "10:00~11:00", "purpose" to "\"$purpose\"")
                assertEquals(200, same.status) { same.body }
                assertEquals(listOf("CONFIRMED", 0), listOf(same.json["status"], same.json["version"]))
            }
            assertEquals(emptyList<String>(), statements.filter { it.startsWith("update ") || it.startsWith("insert ") })
        }
        assertUnchanged(id, "10:00")

        val renamed = booker.change(id, "T-1", "10:00~11:00", "title" to "\"새 제목\"")
        assertEquals(listOf<Any?>("CONFIRMED", 1, "새 제목"), listOf("status", "version", "title").map { renamed.json[it] })
        assertEquals(listOf(mapOf("title" to "비밀 제목") to mapOf("title" to "새 제목")), histories().map { it.before to it.after })
    }

    @Test
    fun `BR-37 BR-38 점검 중인 장소의 예약은 다른 장소로 옮길 수만 있다`() {
        scenario.addPlace("T-1")
        val id = scenario.addBooking("T-1", "member1", "10:00~11:00")
        val other = scenario.addBooking("RM-101", "member1", "14:00~15:00")
        jdbc.sql("UPDATE place SET status = 'MAINTENANCE' WHERE id = 'T-1'").update()

        val rejected = listOf(
            booker.change(id, "T-1", "11:00~12:00"),
            booker.change(id, "T-1", "10:00~11:00", "purpose" to "\"새 목적\""),
            booker.change(id, "T-1", "10:00~11:00", "title" to "\"새 제목\"", "attendeeCount" to "2"),
            booker.change(other, "T-1", "14:00~15:00"),
        )
        assertEquals(List(4) { "PLACE_IN_MAINTENANCE" }, rejected.map { it.code })
        assertUnchanged(id, "10:00")
        assertUnchanged(other, "14:00")
        assertEquals(200, booker.change(id, "RM-301", "11:00~12:00", "attendeeCount" to "2").status)
    }

    @ParameterizedTest
    @CsvSource(
        "RM-101, 10:15~11:00, INVALID_BOOKING_TIME", "RM-101, 11:00~10:00, INVALID_BOOKING_TIME",
        "RM-101, 2027-01-04T09:00~2027-01-04T10:00, START_TIME_PASSED",
        "RM-101, 2027-02-04T10:00~2027-02-04T11:00, BOOKING_WINDOW_EXCEEDED",
        "RM-101, 19:30~20:30, OUTSIDE_OPERATING_HOURS", "RM-101, 10:00~12:30, MAX_DURATION_EXCEEDED",
        "RM-201, 10:00~11:00, ATTENDEE_COUNT_OUT_OF_RANGE", "RM-101, 13:30~14:30, PLACE_TIME_OVERLAP",
        "RM-101, 16:30~17:30, BOOKER_TIME_OVERLAP", "RM-101, 13:00~14:30, BOOKER_TIME_OVERLAP",
        "RM-101, 11:00~12:30, CONSECUTIVE_DURATION_EXCEEDED",
        "RM-999, 10:00~11:00, PLACE_NOT_FOUND",
    )
    fun `BR-10 BR-31 BR-32 검사에 하나라도 실패하면 원래 예약을 유지한다`(placeId: String, time: String, code: String) {
        val id = scenario.addBooking("RM-301", "member1", "08:00~09:00")
        scenario.addBooking("RM-101", "member2", "14:00~15:00")
        scenario.addBooking("RM-102", "member1", "17:00~18:00", "PENDING")
        scenario.addBooking("RM-101", "member1", "12:30~13:30")

        val response = booker.change(id, placeId, time)

        assertEquals(code, response.code) { response.body }
        assertUnchanged(id, "08:00")
    }

    @Test
    fun `BR-13 BR-14 BR-32 현재 구간으로 옮길 수 없다`() {
        val id = scenario.addBooking("RM-101", "member1", "14:00~15:00")
        clock.stopAt("2027-01-05T10:05:00")

        assertEquals("START_TIME_PASSED", booker.change(id, "RM-101", "10:00~11:00").code)
        assertUnchanged(id, "14:00")
    }

    @ParameterizedTest
    @CsvSource("RM-101, 10:30~11:30", "RM-301, 10:00~11:00", "RM-101, 11:00~13:00", "RM-101, 09:00~10:00")
    fun `BR-12 BR-20 BR-21 BR-31 BR-32 변경 중인 예약 자신과는 겹치거나 합산하지 않는다`(placeId: String, time: String) {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")

        val response = booker.change(id, placeId, time)

        assertEquals(200, response.status) { response.body }
    }

    @ParameterizedTest
    @CsvSource("member2, RM-102", "member1, RM-101")
    fun `BR-12 BR-21 BR-27 BR-40 TC-13 장소나 예약자가 같은 지난 승인 대기를 먼저 만료하고 변경을 저장한다`(loginId: String, placeId: String) {
        val expired = scenario.addBooking("RM-102", loginId, "10:00~11:00", "PENDING")
        val id = scenario.addBooking("RM-301", "member1", "14:00~15:00")
        clock.stopAt("2027-01-05T10:05:00")

        // 다른 규칙으로 실패하면 만료도 되돌린다.
        assertEquals("ATTENDEE_COUNT_OUT_OF_RANGE", booker.change(id, placeId, "10:30~11:30", "attendeeCount" to "21").code)
        assertEquals("PENDING", scenario.booking(expired)["status"])

        val statements = sql.record {
            val response = booker.change(id, placeId, "10:30~11:30", CONFIRMED_REAPPROVAL)
            assertEquals(200, response.status) { response.body }
        }

        assertEquals("EXPIRED" to 1L, scenario.booking(expired).let { it["status"] to it["version"] })
        val expected = setOf(
            listOf(null, "EXPIRE", null, "2027-01-05 10:00:00"), listOf("member1", "CHANGE", null, "2027-01-05 10:05:00"),
        )
        assertEquals(expected, histories().map { it.columns }.toSet())
        // 순서가 바뀌면 DB의 겹침 제약에 걸려 위의 변경이 실패한다.
        assertEquals(2, statements.count { it.startsWith("update booking ") }) { statements.joinToString("\n") }
    }

    @Test
    fun `INF-02 예약자, 변경 후 장소, 예약 순서로 for no key update로 잠근다`() {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")

        val statements = sql.record { assertEquals(200, booker.change(id, "RM-301", "10:00~11:00").status) }

        val locks = statements.filter { " for " in it }
        val tables = locks.map { Regex(" from (\\w+) ").find(it)!!.groupValues[1] }
        assertEquals(listOf("member", "place", "booking"), tables) { locks.joinToString("\n") }
        locks.forEach { assertTrue(" for no key update" in it) { it } }
        assertTrue(Regex("order by \\w+\\.id for").containsMatchIn(locks.last())) { locks.last() }
    }

    @Test
    fun `BR-10 BR-29 BR-33 시작 시각 정각부터 값이 같아도 바꿀 수 없다`() {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        clock.stopAt("2027-01-05T09:59:59.999999999")
        assertEquals(200, booker.change(id, "RM-101", "10:00~11:00").status)

        clock.stopAt("2027-01-05T10:00:00")
        for (title in listOf("비밀 제목", "새 제목")) {
            val response = booker.change(id, "RM-101", "10:00~11:00", "title" to "\"$title\"")
            assertEquals(409, response.status) { response.body }
            assertEquals("INVALID_BOOKING_STATUS", response.code)
        }
        assertUnchanged(id, "10:00")
    }

    @ParameterizedTest
    @CsvSource("PENDING, 10:00:00", "REJECTED, 09:00:00", "CANCELLED, 09:00:00", "EXPIRED, 09:00:00", "CONFIRMED, 11:00:00")
    fun `BR-27 BR-29 BR-39 TC-16 끝난 예약은 바꿀 수 없다`(status: String, now: String) {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", status)
        clock.stopAt("2027-01-05T$now")

        assertEquals("INVALID_BOOKING_STATUS", booker.change(id, "RM-102", "14:00~15:00", CONFIRMED_REAPPROVAL).code)
        assertUnchanged(id, "10:00", status)
    }

    @Test
    fun `BR-42 화면을 연 뒤 승인되었으면 이전 화면에서 보낸 변경은 실패한다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        val admin = ApiClient(port).apply { login("admin1") }
        assertEquals(200, admin.approve(id).status)

        val response = booker.change(id, "RM-102", "10:00~11:00", "attendeeCount" to "4", CONFIRMED_REAPPROVAL)

        assertEquals(409, response.status)
        assertEquals("VERSION_MISMATCH", response.code)
        assertEquals("CONFIRMED" to 1L, scenario.booking(id).let { it["status"] to it["version"] })
        assertEquals("VERSION_MISMATCH", booker.change(id, "RM-102", "10:00~11:00").code)
    }

    @ParameterizedTest
    @CsvSource("PENDING, 09:00:00", "CONFIRMED, 09:00:00", "CONFIRMED, 10:30:00", "CANCELLED, 09:00:00", "EXPIRED, 10:30:00")
    fun `BR-03 BR-29 BR-43 TC-27 TC-38 타인의 예약은 상태나 버전과 관계없이 같은 403이다`(status: String, now: String) {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", status)
        clock.stopAt("2027-01-05T$now")
        val admin = ApiClient(port).apply { login("admin1") }

        val expected = """{"detail":"예약자만 할 수 있습니다.","status":403,"title":"Forbidden","code":"NOT_BOOKER"}"""
        for (client in listOf(member2(), admin)) {
            for (version in listOf("0", "7")) {
                val response = client.change(id, "RM-102", "14:00~15:00", "expectedVersion" to version)
                assertEquals(expected, response.body)
            }
        }
        assertUnchanged(id, "10:00", status)
    }

    @Test
    fun `BR-01 BR-02 BR-29 TC-27 관리자도 본인 예약을 바꾼다`() {
        val id = scenario.addBooking("RM-101", "admin1", "10:00~11:00")

        assertEquals(401, ApiClient(port).change(id, "RM-101", "14:00~15:00").status)
        assertEquals(200, ApiClient(port).apply { login("admin1") }.change(id, "RM-101", "14:00~15:00").status)
    }

    @Test
    fun `BR-29 BR-31 BR-42 여러 이유로 실패하면 형식, 존재, 본인, 버전, 상태, 규칙, 안내 순으로 알린다`() {
        val none = UUID(0, 1)
        val others = scenario.addBooking("RM-102", "member2", "14:00~15:00", "CANCELLED")
        val cancelled = scenario.addBooking("RM-102", "member1", "14:00~15:00", "CANCELLED")
        val confirmed = scenario.addBooking("RM-102", "member1", "10:00~11:00")
        val (wrongTime, wrongVersion) = "14:15~14:10" to ("expectedVersion" to "9")

        assertEquals("INVALID_REQUEST", booker.change(none, "RM-102", wrongTime, "title" to "\" \"").code)
        assertEquals("BOOKING_NOT_FOUND", booker.change(none, "RM-102", wrongTime).code)
        assertEquals("PLACE_NOT_FOUND", booker.change(others, "RM-999", wrongTime, wrongVersion).code)
        assertEquals("NOT_BOOKER", booker.change(others, "RM-102", wrongTime, wrongVersion).code)
        assertEquals("VERSION_MISMATCH", booker.change(cancelled, "RM-102", wrongTime, wrongVersion).code)
        assertEquals("INVALID_BOOKING_STATUS", booker.change(cancelled, "RM-102", wrongTime).code)
        assertEquals("PLACE_IN_MAINTENANCE", booker.change(confirmed, "RM-202", wrongTime).code)
        assertEquals("INVALID_BOOKING_TIME", booker.change(confirmed, "RM-102", wrongTime).code)
        assertEquals("ATTENDEE_COUNT_OUT_OF_RANGE", booker.change(confirmed, "RM-102", "10:00~11:00", "attendeeCount" to "21").code)
        assertEquals("REAPPROVAL_NOT_CONFIRMED", booker.change(confirmed, "RM-102", "10:00~11:00", "attendeeCount" to "20").code)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "placeId|''", "placeId|\"\"", "startAt|\"2027-01-05T10:00:00\"", "startAt|''", "endAt|''", "attendeeCount|\"3\"",
            "attendeeCount|''", "title|\" \"", "title|''", "purpose|\"\"", "purpose|''", "expectedVersion|''",
            "expectedVersion|null", "expectedVersion|\"0\"", "reapprovalConfirmed|\"true\"", "reapprovalConfirmed|1",
            "reapprovalConfirmed|null",
        ],
    )
    fun `BR-23 BR-42 형식이 틀렸거나 필수값이 비었으면 400이다`(field: String, value: String) {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")

        val response = booker.change(id, "RM-101", "14:00~15:00", field to value.ifEmpty { null })

        assertEquals(400, response.status) { response.body }
        assertEquals("INVALID_REQUEST", response.code)
        assertUnchanged(id, "10:00")
    }

    @Test
    fun `형식이 틀린 예약 ID는 400이다`() {
        val json = bookingJson("RM-101", "10:00~11:00", "expectedVersion" to "0")
        assertEquals("INVALID_REQUEST", booker.postJson("/api/bookings/1/change", json).code)
    }

    private fun member2() = ApiClient(port).apply { login("member2") }

    private fun assertUnchanged(id: UUID, startAt: String, status: String = "CONFIRMED") {
        val stored = scenario.booking(id)
        assertEquals(listOf(instant(startAt), status, 0L), listOf((stored["start_at"] as java.sql.Timestamp).toInstant(), stored["status"], stored["version"]))
        assertEquals(0, histories().size)
    }

    private class History(val columns: List<Any?>, val before: Map<String, Any?>, val after: Map<String, Any?>)

    private fun histories(): List<History> = jdbc.sql(
        """
        SELECT m.login_id, h.action, h.reason, h.before::text AS before, h.after::text AS after,
               to_char(h.occurred_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI:SS') AS at
        FROM booking_history h LEFT JOIN member m ON m.id = h.actor_id WHERE h.action <> 'APPROVE' ORDER BY h.id
        """,
    ).query().listOfRows().map { row ->
        val columns = listOf("login_id", "action", "reason", "at").map { row[it] }
        History(columns, JsonPath.read(row["before"] as String, "$"), JsonPath.read(row["after"] as String, "$"))
    }

    private companion object {
        val CONFIRMED_REAPPROVAL = "reapprovalConfirmed" to "true"
    }
}

/** 바꾸지 않을 값은 [BookingScenario.addBooking]이 저장한 값이다. 보낼 값은 JSON 그대로 [changes]에 적는다. */
fun ApiClient.change(id: UUID, placeId: String, time: String, vararg changes: Pair<String, String?>): ApiResponse {
    val stored = arrayOf("title" to "\"비밀 제목\"", "purpose" to "\"비밀 목적\"", "attendeeCount" to "3", "expectedVersion" to "0")
    return postJson("/api/bookings/$id/change", bookingJson(placeId, time, *stored, *changes))
}
