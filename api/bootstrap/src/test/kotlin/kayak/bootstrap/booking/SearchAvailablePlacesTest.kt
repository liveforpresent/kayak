package kayak.bootstrap.booking

import com.jayway.jsonpath.JsonPath
import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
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
import java.net.URLEncoder

@IntegrationTest
class SearchAvailablePlacesTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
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
    fun `BR-05 조건과 시간에 맞는 장소를 버전만 빼고 장소 탐색과 같은 항목으로 보여준다`() {
        val response = search("10:00~11:00", "building" to "본관", "attendeeCount" to "6", "amenities" to "MONITOR")

        assertEquals(200, response.status) { response.body }
        assertEquals(listOf("RM-101"), ids(response))
        val searched: List<Map<String, Any?>> = JsonPath.read(member1.get("/api/places").body, "$.places[?(@.id == 'RM-101')]")
        assertEquals(searched.map { it - "version" }, JsonPath.read(response.body, "$.places"))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "building=별관|RM-301", "building=없는 건물|''", "floor=3|RM-101 RM-102", "attendeeCount=20|RM-102",
            "amenities=WHITEBOARD,VIDEO_CONF|RM-101 RM-102", "building=&floor=&amenities=|RM-101 RM-102 RM-201 RM-301",
        ],
    )
    fun `BR-05 BR-37 장소 조건으로 거르고 점검 중인 장소는 뺀다`(conditions: String, expected: String) {
        val pairs = conditions.split("&").map { it.substringBefore('=') to it.substringAfter('=') }

        assertEquals(expected.split(" ").filter { it.isNotEmpty() }, ids(search("10:00~11:00", *pairs.toTypedArray())))
    }

    @Test
    fun `BR-05 본인의 다른 예약과 연속 합산은 검색에서 보지 않는다`() {
        scenario.addBooking("RM-301", "member1", "10:00~11:00")
        scenario.addBooking("RM-101", "member1", "08:00~10:00")

        val found = ids(search("10:00~11:00"))

        assertTrue("RM-101" in found && "RM-301" !in found) { "$found" }
        assertEquals("BOOKER_TIME_OVERLAP", member1.book("RM-101", "10:00~11:00").code)
    }

    @Test
    fun `BR-10 BR-27 TC-16 승인 대기는 시작 시각 정각부터 다른 예약을 막지 않는다`() {
        scenario.addPlace("T-1")
        scenario.addBooking("T-1", "member2", "10:00~11:00", "PENDING")

        clock.stopAt("2027-01-05T09:59:59.999999999")
        assertTrue("T-1" !in ids(search("10:30~11:30")))

        clock.stopAt("2027-01-05T10:00:00")
        assertTrue("T-1" in ids(search("10:30~11:30")))
    }

    @Test
    fun `BR-05 BR-12~BR-22 BR-27 BR-37 TC-22 검색에 나온 장소만 신청할 수 있다`() {
        clock.stopAt("2027-01-05T10:05:00")
        scenario.addPlace("T-ALLDAY", maxBookingMinutes = 600)
        jdbc.sql("UPDATE place SET open_minute = 0, close_minute = 1440 WHERE id = 'T-ALLDAY'").update()
        listOf("T-CONFIRMED", "T-PENDING", "T-EXPIRED", "T-CLOSED").forEach { scenario.addPlace(it) }
        scenario.addBooking("T-CONFIRMED", "member2", "14:00~15:00", "CONFIRMED")
        scenario.addBooking("T-PENDING", "member2", "15:00~16:00", "PENDING")
        scenario.addBooking("T-EXPIRED", "member2", "10:00~12:00", "PENDING")
        scenario.addBooking("T-CLOSED", "member2", "14:00~22:00", "CANCELLED")
        val places = jdbc.sql("SELECT id FROM place ORDER BY id").query(String::class.java).list().filterNotNull()

        val found = mutableSetOf<String>()
        for (time in TIMES) {
            for (attendeeCount in listOf(1, 7)) {
                val searched = ids(search(time, "attendeeCount" to "$attendeeCount"))
                val booked = places.filter { canBook(it, time, attendeeCount) }
                assertEquals(booked.sorted(), searched.sorted()) { "$time, ${attendeeCount}명" }
                found += searched
            }
        }
        assertEquals(places.toSet() - "RM-202", found)
    }

    @ParameterizedTest
    @CsvSource(
        "11:00~10:00, 422, INVALID_SEARCH_PERIOD", "11:10~10:05, 422, INVALID_SEARCH_PERIOD",
        "10:00~10:00, 422, INVALID_BOOKING_TIME", "10:15~11:00, 422, INVALID_BOOKING_TIME",
    )
    fun `BR-05 BR-11 예약할 수 없는 시간대는 이유를 알린다`(time: String, status: Int, code: String) {
        val response = search(time)

        assertEquals(status, response.status) { response.body }
        assertEquals(code, response.code)
    }

    @Test
    fun `BR-05 BR-13 형식은 맞지만 예약할 곳이 없으면 빈 목록이다`() {
        for (time in listOf("2027-01-04T07:00~2027-01-04T08:00", "9999-12-31T10:00~9999-12-31T11:00")) {
            val response = search(time)
            assertEquals(200, response.status) { response.body }
            assertEquals(emptyList<String>(), ids(response))
        }
    }

    @ParameterizedTest
    @CsvSource(
        "''", "startAt=2027-01-05T10:00:00%2B09:00", "endAt=2027-01-05T10:00:00%2B09:00",
        "startAt=&endAt=2027-01-05T11:00:00%2B09:00", "startAt=2027-01-05T10:00:00&endAt=2027-01-05T11:00:00",
        // 인코딩하지 않은 +는 공백으로 읽힌다.
        "startAt=2027-01-05T10:00:00+09:00&endAt=2027-01-05T11:00:00+09:00",
        "startAt=%2B10000-01-05T10:00:00Z&endAt=%2B10000-01-05T11:00:00Z",
        "startAt=2027-01-05T01:00:00Z&endAt=2027-01-05T02:00:00Z&attendeeCount=0",
        "startAt=2027-01-05T01:00:00Z&endAt=2027-01-05T02:00:00Z&floor=third",
        "startAt=2027-01-05T01:00:00Z&endAt=2027-01-05T02:00:00Z&building=%EB%B3%B8%00%EA%B4%80",
        "startAt=2027-01-05T01:00:00Z&endAt=2027-01-05T02:00:00Z&amenities=A%00B",
    )
    fun `BR-05 형식이 틀린 조건은 400이다`(query: String) {
        val response = member1.get("/api/places/available?$query")

        assertEquals(400, response.status) { response.body }
        assertEquals("INVALID_REQUEST", response.code)
    }

    @Test
    fun `BR-01 BR-05 로그인하지 않으면 검색할 수 없다`() {
        assertEquals(401, ApiClient(port).get("/api/places/available").status)
    }

    /** 신청해 보고 처음 상태로 되돌린다. */
    private fun canBook(placeId: String, time: String, attendeeCount: Int): Boolean {
        val response = member1.book(placeId, time, "attendeeCount" to "$attendeeCount")
        assertTrue(response.status in setOf(201, 409, 422)) { response.body }
        jdbc.sql("DELETE FROM booking_history").update()
        jdbc.sql("DELETE FROM booking WHERE booker_id = (SELECT id FROM member WHERE login_id = 'member1')").update()
        jdbc.sql("UPDATE booking SET status = 'PENDING' WHERE status = 'EXPIRED'").update()
        return response.status == 201
    }

    private fun search(time: String, vararg conditions: Pair<String, String>): ApiResponse {
        val (startAt, endAt) = time.split("~").map { "${if ('T' in it) it else "2027-01-05T$it"}:00+09:00" }
        val query = (listOf("startAt" to startAt, "endAt" to endAt) + conditions)
            .joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        return member1.get("/api/places/available?$query")
    }

    private fun ids(response: ApiResponse): List<String> = JsonPath.read(response.body, "$.places[*].id")

    private companion object {
        /** 현재 시각 10:05의 앞뒤, 운영시간과 최대 시간의 경계, 자정, 30일과 90일의 경계. */
        val TIMES = listOf(
            "09:30~10:30", "10:00~11:00", "10:30~11:30", "08:00~09:00", "17:30~18:30", "19:00~20:00", "19:30~20:30",
            "14:00~14:30", "13:00~14:00", "14:30~15:30", "14:00~16:00", "14:00~16:30", "14:00~17:00", "14:00~17:30",
            "14:00~18:00", "14:00~22:00", "13:30~22:00", "12:00~22:00", "11:30~22:00",
            "23:00~2027-01-06T00:00", "23:30~2027-01-06T00:30",
            "2027-02-04T10:00~2027-02-04T11:00", "2027-02-05T10:00~2027-02-05T11:00",
            "2027-04-05T10:00~2027-04-05T11:00", "2027-04-06T10:00~2027-04-06T11:00",
        )
    }
}
