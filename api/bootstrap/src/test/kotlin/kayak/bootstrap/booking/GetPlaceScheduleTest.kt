package kayak.bootstrap.booking

import com.jayway.jsonpath.JsonPath
import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestClock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID

/** member1은 타인, member2는 예약자, admin1은 관리자다. */
@IntegrationTest
class GetPlaceScheduleTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
) {
    private val other = ApiClient(port)
    private val booker = ApiClient(port)
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        other.login("member1")
        booker.login("member2")
        admin.login("admin1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-04 BR-44 타인에게는 시간과 예약자만, 예약자와 관리자에게는 전체 내용을 보여준다`() {
        val id = scenario.addBooking("RM-102", "member2", "10:00~11:00", "PENDING")
        val time = mapOf(
            "startAt" to "2027-01-05T10:00:00+09:00",
            "endAt" to "2027-01-05T11:00:00+09:00",
            "bookerName" to jdbc.sql("SELECT name FROM member WHERE login_id = 'member2'").query(String::class.java).single(),
        )
        val details = mapOf(
            "id" to id.toString(), "title" to "비밀 제목", "purpose" to "비밀 목적", "attendeeCount" to 3,
            "status" to "PENDING", "version" to 0,
        )

        val response = other.schedule("RM-102", TUESDAY)
        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("startDate" to "2027-01-05", "endDate" to "2027-01-05"), response.json - "bookings")
        assertEquals(listOf(time + ("details" to null)), bookings(response))
        assertEquals(listOf(time + ("details" to details)), bookings(booker.schedule("RM-102", TUESDAY)))
        assertEquals(listOf(time + ("details" to details)), bookings(admin.schedule("RM-102", TUESDAY)))
    }

    @Test
    fun `BR-04 BR-27 BR-44 TC-16 TC-32 역할과 조건에 따라 보이는 예약이 다르다`() {
        scenario.addBooking("RM-102", "member2", "09:00~10:00", "CONFIRMED")
        val expired = scenario.addBooking("RM-102", "member2", "10:00~11:00", "PENDING")
        scenario.addBooking("RM-102", "member2", "13:00~14:00", "PENDING")
        scenario.addBooking("RM-102", "member2", "14:00~15:00", "CANCELLED")
        scenario.addBooking("RM-102", "member2", "15:00~16:00", "CONFIRMED")
        scenario.addBooking("RM-102", "member2", "16:00~17:00", "REJECTED")
        clock.stopAt("2027-01-05T10:05:00")

        assertEquals(listOf("13:00", "15:00"), startTimes(other.schedule("RM-102")))
        assertEquals(listOf("09:00", "13:00", "15:00"), startTimes(booker.schedule("RM-102")))
        assertEquals(listOf("09:00", "13:00", "15:00"), startTimes(admin.schedule("RM-102")))

        val all = admin.schedule("RM-102", "includeInactive=true")
        assertEquals(listOf("09:00", "10:00", "13:00", "14:00", "15:00", "16:00"), startTimes(all))
        val statuses: List<String> = JsonPath.read(all.body, "$.bookings[*].details.status")
        assertEquals(listOf("ENDED", "EXPIRED", "PENDING", "CANCELLED", "CONFIRMED", "REJECTED"), statuses)
        assertEquals("PENDING", scenario.booking(expired)["status"])

        for (member in listOf(other, booker)) {
            val rejected = member.schedule("RM-102", "includeInactive=true")
            assertEquals(403, rejected.status)
            assertEquals("ADMIN_REQUIRED", rejected.code)
        }
    }

    @Test
    fun `BR-27 BR-44 TC-16 승인 대기는 시작 시각 정각부터 일정에서 빠진다`() {
        scenario.addBooking("RM-102", "member2", "10:00~11:00", "PENDING")

        clock.stopAt("2027-01-05T09:59:59.999999999")
        assertEquals(listOf("10:00"), startTimes(other.schedule("RM-102")))

        clock.stopAt("2027-01-05T10:00:00")
        assertEquals(emptyList<String>(), startTimes(other.schedule("RM-102")))
    }

    @Test
    fun `BR-04 BR-35 TC-30 끝난 예약은 실제 종료 시각부터 타인에게 보이지 않는다`() {
        val id = scenario.addBooking("RM-101", "member2", "10:00~12:00")
        clock.stopAt("2027-01-05T10:40:00")
        assertEquals(200, booker.returnEarly(id).status)

        clock.stopAt("2027-01-05T10:59:59.999999999")
        assertEquals(listOf("10:00"), startTimes(other.schedule("RM-101")))

        clock.stopAt("2027-01-05T11:00:00")
        assertEquals(emptyList<String>(), startTimes(other.schedule("RM-101")))
        assertEquals(listOf("10:00"), startTimes(booker.schedule("RM-101")))
        assertEquals(listOf("10:00"), startTimes(admin.schedule("RM-101")))
    }

    @Test
    fun `BR-10 BR-44 TC-33 최대 31일이고 기간을 생략하면 한국 날짜로 오늘 하루다`() {
        scenario.addBooking("RM-101", "member2", "2027-01-04T10:00~2027-01-04T11:00")
        scenario.addBooking("RM-101", "member2", "12:00~13:00")
        scenario.addBooking("RM-101", "member2", "2027-02-03T19:00~2027-02-03T20:00")
        scenario.addBooking("RM-101", "member2", "2027-02-04T08:00~2027-02-04T09:00")

        val month = other.schedule("RM-101", "startDate=2027-01-04&endDate=2027-02-03")
        assertEquals(listOf("10:00", "12:00", "19:00"), startTimes(month))

        val tooLong = other.schedule("RM-101", "startDate=2027-01-04&endDate=2027-02-04")
        assertEquals(400, tooLong.status)
        assertEquals("QUERY_LIMIT_EXCEEDED", tooLong.code)

        clock.stopAt("2027-01-05T08:00:00")
        for (query in listOf("", "startDate=&endDate=")) {
            val today = other.schedule("RM-101", query)
            assertEquals("2027-01-05", today.json["startDate"])
            assertEquals("2027-01-05", today.json["endDate"])
            assertEquals(listOf("12:00"), startTimes(today))
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `BR-17 BR-44 TC-34 기간에 일부라도 겹치는 예약을 한 번씩 보여준다`(includeInactive: Boolean) {
        scenario.addBooking("RM-301", "member2", "2027-01-05T23:00~2027-01-06T01:00")
        scenario.addBooking("RM-301", "member2", "2027-01-07T23:00~2027-01-08T00:00")
        fun times(startDate: String, endDate: String, placeId: String = "RM-301"): List<String> {
            val period = "startDate=2027-01-$startDate&endDate=2027-01-$endDate"
            return startTimes(admin.schedule(placeId, "$period&includeInactive=$includeInactive"))
        }

        assertEquals(listOf("23:00"), times("05", "05"))
        assertEquals(listOf("23:00"), times("06", "06"))
        assertEquals(listOf("23:00"), times("05", "06"))
        assertEquals(emptyList<String>(), times("08", "08"))

        scenario.addBooking("RM-301", "member2", "2027-01-10T00:00~2027-01-10T01:00")
        assertEquals(emptyList<String>(), times("09", "09"))
        assertEquals(listOf("00:00"), times("10", "10"))

        scenario.addPlace("T-X", maxBookingMinutes = 4320)
        scenario.addBooking("T-X", "admin1", "2027-01-05T10:00~2027-01-08T10:00")
        assertEquals(listOf("10:00"), times("06", "07", "T-X"))
    }

    @Test
    fun `BR-44 시작 시각이 빠른 순으로, 같으면 ID순으로 보여주고 다른 장소는 섞지 않는다`() {
        val late = scenario.addBooking("RM-101", "member2", "14:00~15:00")
        val inserted = List(3) { scenario.addBooking("RM-101", "member2", "10:00~11:00", "CANCELLED") }
        // 저장한 순서와 ID순이 다르도록 마지막 예약에 가장 작은 ID를 준다.
        val smallest = UUID(0, 1)
        jdbc.sql("UPDATE booking SET id = :new WHERE id = :old").param("new", smallest).param("old", inserted.last()).update()
        val same = listOf(smallest) + inserted.dropLast(1)
        scenario.addBooking("RM-301", "member2", "12:00~13:00")

        val response = admin.schedule("RM-101", "$TUESDAY&includeInactive=true")

        val ids: List<String> = JsonPath.read(response.body, "$.bookings[*].details.id")
        assertEquals((same + late).map { it.toString() }, ids)
    }

    @ParameterizedTest
    @CsvSource(
        "RM-101, startDate=2027-01-04, 400, INVALID_REQUEST", "RM-101, endDate=2027-01-04, 400, INVALID_REQUEST",
        "RM-101, startDate=2027-1-4&endDate=2027-01-04, 400, INVALID_REQUEST",
        "RM-101, startDate=2027-02-30&endDate=2027-03-01, 400, INVALID_REQUEST",
        "RM-101, startDate=2027-01-04T00:00:00%2B09:00&endDate=2027-01-04, 400, INVALID_REQUEST",
        "RM-101, startDate=%2B999999999-12-31&endDate=%2B999999999-12-31, 400, INVALID_REQUEST",
        "RM-101, includeInactive=maybe, 400, INVALID_REQUEST",
        "RM-101, startDate=2027-01-05&endDate=2027-01-04, 422, INVALID_SEARCH_PERIOD",
        "RM-999, '', 404, PLACE_NOT_FOUND",
        // 여러 이유로 실패하면 형식, 관리자 역할, 장소, 기간 순으로 알린다.
        "RM-999, startDate=2027-01-04&endDate=2027-02-04&includeInactive=true, 400, QUERY_LIMIT_EXCEEDED",
        "RM-999, startDate=2027-01-05&endDate=2027-01-04&includeInactive=true, 403, ADMIN_REQUIRED",
        "RM-999, startDate=2027-01-05&endDate=2027-01-04, 404, PLACE_NOT_FOUND",
    )
    fun `BR-44 잘못된 조회는 이유를 알린다`(placeId: String, query: String, status: Int, code: String) {
        val response = other.schedule(placeId, query)

        assertEquals(status, response.status) { response.body }
        assertEquals(code, response.code)
    }

    @Test
    fun `BR-01 BR-44 로그인하지 않으면 조회할 수 없다`() {
        assertEquals(401, ApiClient(port).schedule("RM-101").status)
    }

    @Test
    fun `BR-37 BR-44 점검 중인 장소의 일정도 볼 수 있다`() {
        scenario.addBooking("RM-202", "member2", "10:00~11:00")
        assertEquals(listOf("10:00"), startTimes(other.schedule("RM-202", TUESDAY)))
    }

    private fun ApiClient.schedule(placeId: String, query: String = ""): ApiResponse =
        get("/api/places/$placeId/schedule?$query")

    private fun bookings(response: ApiResponse): List<Map<String, Any?>> = JsonPath.read(response.body, "$.bookings")

    private fun startTimes(response: ApiResponse): List<String> =
        bookings(response).map { (it["startAt"] as String).substring(11, 16) }

    private companion object {
        const val TUESDAY = "startDate=2027-01-05&endDate=2027-01-05"
    }
}
