package kayak.bootstrap.place

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.SqlRecorder
import kayak.bootstrap.TestClock
import kayak.bootstrap.booking.BookingScenario
import kayak.bootstrap.booking.approve
import kayak.bootstrap.booking.book
import kayak.bootstrap.booking.change
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient

/** T-1은 정원 10명, 24시간, 최대 시간 제한 없음, 승인이 필요 없는 장소다. */
@IntegrationTest
class ChangePlaceSettingsTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val sql: SqlRecorder,
    private val jdbc: JdbcClient,
) {
    private val admin = ApiClient(port)
    private val member = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        scenario.addPlace("T-1")
        admin.login("admin1")
        member.login("member1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-08 BR-40 설정을 모두 바꾸고 변경자와 시각과 전후 값을 남긴다`() {
        clock.stopAt("2027-01-05T10:00:01")
        val settings = mapOf(
            "status" to "MAINTENANCE",
            "operatingHours" to mapOf("start" to "08:00", "end" to "24:00"),
            "maxBookingMinutes" to 60,
            "capacity" to 4,
            "requiresApproval" to true,
        )

        val response = admin.changeSettings(
            "T-1",
            "status" to "\"MAINTENANCE\"",
            "operatingHours" to """{"start":"08:00","end":"24:00"}""",
            "maxBookingMinutes" to "60",
            "capacity" to "4",
            "requiresApproval" to "true",
        )

        assertEquals(200, response.status) { response.body }
        assertEquals(settings + mapOf("id" to "T-1", "version" to 1), response.json)
        assertEquals(settings + ("version" to 1), searched("T-1").filterKeys { it in settings || it == "version" })
        val before = mapOf(
            "status" to "ACTIVE", "operatingHours" to null, "maxBookingMinutes" to null, "capacity" to 10, "requiresApproval" to false,
        )
        val expected = mapOf(
            "actorName" to "관리자1", "changedAt" to "2027-01-05T10:00:01+09:00", "before" to before, "after" to settings,
        )
        assertEquals(listOf(expected), changes("T-1"))
    }

    @Test
    fun `BR-08 운영시간과 최대 시간을 null로 바꾸면 24시간이고 제한이 없으며 바뀐 항목만 남긴다`() {
        val hours = "operatingHours" to """{"start":"09:00","end":"18:00"}"""
        assertEquals(200, admin.changeSettings("T-1", hours, "maxBookingMinutes" to "30", "capacity" to "1").status)
        assertEquals("OUTSIDE_OPERATING_HOURS", member.book("T-1", "20:00~21:00", "attendeeCount" to "1").code)

        assertEquals(200, admin.changeSettings("T-1", "capacity" to "1", "expectedVersion" to "1").status)

        assertEquals(201, member.book("T-1", "20:00~23:00", "attendeeCount" to "1").status)
        val change = changes("T-1").first()
        assertEquals(
            mapOf("operatingHours" to mapOf("start" to "09:00", "end" to "18:00"), "maxBookingMinutes" to 30), change["before"],
        )
        assertEquals(mapOf("operatingHours" to null, "maxBookingMinutes" to null), change["after"])
    }

    @Test
    fun `BR-08 BR-42 TC-31 값이 같으면 버전과 이력을 바꾸지 않아 다른 관리자가 이어서 바꿀 수 있다`() {
        val same = admin.changeSettings("T-1")
        assertEquals(200, same.status) { same.body }
        assertEquals(0, same.json["version"])

        val admin2 = ApiClient(port).apply { login("admin2") }
        assertEquals(200, admin2.changeSettings("T-1", "maxBookingMinutes" to "60").status)

        assertEquals(listOf("관리자2"), changes("T-1").map { it["actorName"] })
    }

    @Test
    fun `BR-42 TC-31 본 뒤로 바뀌었으면 처음 본 값을 그대로 저장해도 거절한다`() {
        assertEquals(200, admin.changeSettings("T-1", "capacity" to "5").status)
        val admin2 = ApiClient(port).apply { login("admin2") }

        assertEquals("VERSION_MISMATCH", admin2.changeSettings("T-1").code)
        // 값이 틀렸어도 버전을 먼저 알린다.
        assertEquals("VERSION_MISMATCH", admin2.changeSettings("T-1", "capacity" to "0").code)
        assertEquals(5, place("T-1")["capacity"])

        // 처음 값으로 돌아왔어도 이전 화면의 요청은 실패한다.
        assertEquals(200, admin.changeSettings("T-1", "expectedVersion" to "1").status)
        val stale = admin2.changeSettings("T-1", "capacity" to "7")
        assertEquals(409, stale.status)
        assertEquals("VERSION_MISMATCH", stale.code)
        assertEquals(2, changes("T-1").size)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "capacity|0", "capacity|-1", "maxBookingMinutes|29", "maxBookingMinutes|0",
            "status|\"CLOSED\"", "status|\"active\"",
            "operatingHours|{\"start\":\"18:00\",\"end\":\"09:00\"}", "operatingHours|{\"start\":\"09:00\",\"end\":\"09:00\"}",
            "operatingHours|{\"start\":\"09:00\",\"end\":\"00:00\"}", "operatingHours|{\"start\":\"9:00\",\"end\":\"18:00\"}",
        ],
    )
    fun `BR-07 BR-08 기준을 어긴 값은 422이고 저장하지 않는다`(item: String, value: String) {
        val response = admin.changeSettings("T-1", "requiresApproval" to "true", item to value)

        assertEquals(422, response.status) { response.body }
        assertEquals("INVALID_PLACE_SETTINGS", response.code)
        assertUnchanged()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        nullValues = ["빠짐"],
        value = [
            "expectedVersion|빠짐", "status|빠짐", "operatingHours|빠짐", "maxBookingMinutes|빠짐", "capacity|빠짐",
            "requiresApproval|빠짐", "status|null", "capacity|null", "requiresApproval|null", "expectedVersion|null",
            "capacity|6.5", "capacity|\"6\"", "maxBookingMinutes|\"60\"", "requiresApproval|\"true\"", "status|1",
            "operatingHours|\"24시간\"", "operatingHours|{\"start\":\"09:00\"}", "operatingHours|{\"start\":null,\"end\":\"18:00\"}",
            "operatingHours|{\"start\":9,\"end\":\"18:00\"}",
        ],
    )
    fun `BR-08 항목이 빠졌거나 자료형이 다르면 400이고 저장하지 않는다`(item: String, value: String?) {
        val response = admin.changeSettings("T-1", item to value)

        assertEquals(400, response.status) { response.body }
        assertEquals("INVALID_REQUEST", response.code)
        assertUnchanged()
    }

    @Test
    fun `BR-01 BR-08 TC-27 관리자만 바꿀 수 있고 없는 장소는 404다`() {
        val anonymous = ApiClient(port)
        assertEquals(401, anonymous.changeSettings("T-1", "capacity" to "5").status)
        for (placeId in listOf("T-1", "T-999")) {
            val rejected = member.changeSettings(placeId, "capacity" to "5")
            assertEquals(403, rejected.status)
            assertEquals("ADMIN_REQUIRED", rejected.code)
        }
        assertUnchanged()

        val missing = admin.changeSettings("T-999")
        assertEquals(404, missing.status)
        assertEquals("PLACE_NOT_FOUND", missing.code)
    }

    @Test
    fun `BR-08 TC-27 구성원도 관리자도 장소를 추가하거나 삭제할 수 없다`() {
        val place = """{"id":"T-2","name":"새 장소","building":"본관","floor":1,"capacity":4}"""
        val requests = listOf(member, admin).flatMap { client ->
            listOf(
                client.postJson("/api/places", place),
                client.postJson("/api/admin/places", place),
                client.putJson("/api/admin/places/T-2", place),
                client.delete("/api/places/T-1"),
                client.delete("/api/admin/places/T-1"),
            )
        }

        assertTrue(requests.all { it.status in setOf(404, 405) }) { requests.joinToString { "${it.status} ${it.body}" } }
        val ids = listOfMaps(admin.get("/api/places"), "places").map { it["id"] }
        assertEquals(listOf("RM-101", "RM-102", "RM-201", "RM-202", "RM-301", "T-1"), ids)
    }

    @Test
    fun `BR-09 BR-32 TC-09 설정을 줄여도 있던 예약은 그대로이고 시간을 바꿀 때 현재 설정으로 검사한다`() {
        val front = scenario.addBooking("T-1", "member1", "10:00~11:00")
        val back = scenario.addBooking("T-1", "member1", "11:00~12:00")
        val evening = scenario.addBooking("T-1", "member1", "19:00~20:00")
        val before = scenario.bookings()

        val hours = "operatingHours" to """{"start":"08:00","end":"18:00"}"""
        assertEquals(200, admin.changeSettings("T-1", hours, "maxBookingMinutes" to "60", "requiresApproval" to "true").status)

        assertEquals(before, scenario.bookings())
        assertEquals("OUTSIDE_OPERATING_HOURS", member.book("T-1", "18:00~19:00").code)
        val confirmed = "reapprovalConfirmed" to "true"
        assertEquals("OUTSIDE_OPERATING_HOURS", member.change(evening, "T-1", "18:30~19:30", confirmed).code)
        assertEquals("CONSECUTIVE_DURATION_EXCEEDED", member.change(back, "T-1", "11:00~11:30", confirmed).code)
        val shortened = member.change(front, "T-1", "10:00~10:30", confirmed)
        assertEquals("PENDING", shortened.json["status"]) { shortened.body }

        val reduced = arrayOf(hours, "maxBookingMinutes" to "60", "requiresApproval" to "true", "capacity" to "2")
        assertEquals(200, admin.changeSettings("T-1", *reduced, "expectedVersion" to "1").status)
        assertEquals("ATTENDEE_COUNT_OUT_OF_RANGE", member.change(back, "T-1", "14:00~15:00", confirmed).code)
    }

    @Test
    fun `BR-23 BR-31 TC-25 승인이 필요하게 바뀌면 이어지는 신청과 변경이 승인 대기가 된다`() {
        val pending = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        assertEquals(200, admin.changeSettings("T-1", "requiresApproval" to "true").status)

        assertEquals("PENDING", member.book("T-1", "14:00~15:00").json["status"])
        val moved = member.change(pending, "T-1", "10:00~11:00")
        assertEquals("PENDING", moved.json["status"]) { moved.body }

        clock.stopAt("2027-01-05T16:05:00")
        assertEquals("START_TIME_PASSED", member.book("T-1", "16:00~17:00").code)
    }

    @Test
    fun `BR-37 점검으로 바꿔도 있던 예약은 남고 점검이 풀리면 바로 신청하고 승인할 수 있다`() {
        val pending = scenario.addBooking("T-1", "member1", "10:00~11:00", "PENDING")
        assertEquals(200, admin.changeSettings("T-1", "status" to "\"MAINTENANCE\"").status)

        assertEquals("PENDING", scenario.booking(pending)["status"])
        assertEquals("PLACE_IN_MAINTENANCE", member.book("T-1", "14:00~15:00").code)
        assertEquals("PLACE_IN_MAINTENANCE", admin.approve(pending).code)

        assertEquals(200, admin.changeSettings("T-1", "expectedVersion" to "1").status)
        assertEquals(201, member.book("T-1", "14:00~15:00").status)
        assertEquals(200, admin.approve(pending).status)
    }

    @Test
    fun `INF-06 장소를 잠그고 같은 행을 한 번만 수정하며 버전은 1만 오른다`() {
        val statements = sql.record { assertEquals(200, admin.changeSettings("T-1", "capacity" to "5").status) }

        assertEquals(1, statements.count { "from place " in it && " for no key update" in it }) { statements.joinToString("\n") }
        assertEquals(1, statements.count { it.startsWith("update place ") })
        assertEquals(0, statements.count { it.startsWith("insert into place ") })
        assertEquals(1L, place("T-1")["version"])
    }

    private fun assertUnchanged() {
        val columns = place("T-1").filterKeys { it in setOf("status", "capacity", "requires_approval", "version") }
        assertEquals(mapOf("status" to "ACTIVE", "capacity" to 10, "requires_approval" to false, "version" to 0L), columns)
        assertTrue(changes("T-1").isEmpty())
    }

    private fun place(id: String): Map<String, Any?> =
        jdbc.sql("SELECT status, capacity, requires_approval, version FROM place WHERE id = :id").param("id", id).query().singleRow()

    private fun searched(id: String): Map<String, Any?> = listOfMaps(admin.get("/api/places"), "places").single { it["id"] == id }

    private fun changes(placeId: String) = listOfMaps(admin.get("/api/admin/places/$placeId/history"), "changes")
}

/** T-1의 처음 설정을 보낸다. [changes]의 값은 JSON 그대로 쓰고, null이면 항목을 뺀다. */
fun ApiClient.changeSettings(placeId: String, vararg changes: Pair<String, String?>): ApiResponse {
    val fields = linkedMapOf<String, String?>(
        "expectedVersion" to "0", "status" to "\"ACTIVE\"", "operatingHours" to "null", "maxBookingMinutes" to "null",
        "capacity" to "10", "requiresApproval" to "false",
    ) + changes
    val json = fields.filterValues { it != null }.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
    return putJson("/api/admin/places/$placeId/settings", json)
}

@Suppress("UNCHECKED_CAST")
fun listOfMaps(response: ApiResponse, name: String): List<Map<String, Any?>> {
    assertEquals(200, response.status) { response.body }
    return response.json[name] as List<Map<String, Any?>>
}
