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

@IntegrationTest
class ListMyBookingsTest(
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
    fun `BR-45 신청한 예약의 내용과 장소를 보여준다`() {
        val created = member1.book("RM-102", "10:00~11:00").json

        val response = list()

        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("page" to 0, "size" to 20, "totalCount" to 1), response.json - "bookings")
        assertEquals(listOf(created + place("RM-102") + mapOf("reason" to null, "earlyEnd" to null)), bookings(response))
    }

    @Test
    fun `BR-01 BR-45 로그인하지 않으면 조회할 수 없다`() {
        val response = ApiClient(port).get("/api/bookings/me")

        assertEquals(401, response.status)
        assertEquals("UNAUTHENTICATED", response.code)
    }

    @Test
    fun `BR-04 BR-45 관리자에게도 본인의 예약만 보여준다`() {
        val mine = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        val admins = scenario.addBooking("RM-102", "admin1", "10:00~11:00")
        scenario.addBooking("RM-301", "member2", "10:00~11:00")
        val admin = ApiClient(port).apply { login("admin1") }

        assertEquals(listOf(mine), ids(list()))
        assertEquals(listOf(admins), ids(admin.get("/api/bookings/me")))
        assertEquals(1, list().json["totalCount"])
    }

    @Test
    fun `BR-45 TC-35 모든 상태를 예정은 빠른 순, 지난 예약은 늦은 순으로 보여준다`() {
        val third = scenario.addBooking("RM-101", "member1", "14:00~15:00", "CANCELLED")
        val first = scenario.addBooking("RM-102", "member1", "10:00~11:00", "REJECTED")
        val second = scenario.addBooking("RM-101", "member1", "12:00~13:00", "PENDING")
        val fourth = scenario.addBooking("RM-101", "member1", "16:00~17:00")
        val all = listOf(first to "REJECTED", second to "PENDING", third to "CANCELLED", fourth to "CONFIRMED")
        assertEquals(all, statuses(list()))
        assertEquals(all, statuses(list("period=UPCOMING")))
        assertEquals(emptyList<Any>(), ids(list("period=PAST")))

        clock.stopAt("2027-01-05T15:00:00")
        assertEquals(listOf(fourth to "CONFIRMED"), statuses(list()))
        val past = listOf(third to "CANCELLED", second to "EXPIRED", first to "REJECTED")
        assertEquals(past, statuses(list("period=PAST")))
    }

    @ParameterizedTest
    @CsvSource(
        "2027-01-05T09:59:59, UPCOMING, CONFIRMED", "2027-01-05T10:00:00, UPCOMING, IN_USE",
        "2027-01-05T10:59:59.999999999, UPCOMING, IN_USE", "2027-01-05T11:00:00, PAST, ENDED",
    )
    fun `BR-39 BR-45 원래 종료 시각 정각부터 지난 예약이다`(now: String, period: String, status: String) {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        clock.stopAt(now)

        assertEquals(listOf(id to status), statuses(list("period=$period")))
        val other = if (period == "PAST") "UPCOMING" else "PAST"
        assertEquals(0, list("period=$other").json["totalCount"])
    }

    @ParameterizedTest
    @CsvSource("RETURN_EARLY, ", "END_EARLY, 긴급 점검")
    fun `BR-35 BR-36 BR-45 TC-36 일찍 끝난 예약은 원래 종료 시각까지 예정 목록에 실제 종료 시각과 이유가 나온다`(
        earlyEnd: String,
        reason: String?,
    ) {
        val id = scenario.addBooking("RM-101", "member1", "10:00~12:00")
        clock.stopAt("2027-01-05T10:40:00")
        val ended = if (earlyEnd == "END_EARLY") admin().endEarly(id) else member1.returnEarly(id)
        assertEquals(200, ended.status) { ended.body }

        clock.stopAt("2027-01-05T11:59:59")
        val booking = bookings(list()).single()
        assertEquals("2027-01-05T11:00:00+09:00", booking["endAt"])
        assertEquals("ENDED", booking["status"])
        assertEquals(earlyEnd to reason, booking["earlyEnd"] to booking["reason"])

        clock.stopAt("2027-01-05T12:00:00")
        assertEquals(emptyList<Any>(), ids(list()))
        assertEquals(listOf(id), ids(list("period=PAST")))
    }

    @Test
    fun `BR-36 BR-45 TC-36 종료 시각을 바꾼 예약은 바꾼 종료 시각부터 지난 예약이다`() {
        val id = scenario.addBooking("RM-101", "member1", "10:00~12:00")
        assertEquals(200, member1.change(id, "RM-101", "10:00~11:30").status)
        clock.stopAt("2027-01-05T10:40:00")
        assertEquals(200, admin().endEarly(id, expectedVersion = 1).status)

        clock.stopAt("2027-01-05T11:29:59")
        assertEquals(listOf(id to "ENDED"), statuses(list()))
        clock.stopAt("2027-01-05T11:30:00")
        assertEquals(emptyList<Any>(), ids(list()))
        assertEquals(listOf(id), ids(list("period=PAST")))
    }

    @Test
    fun `BR-45 서버 시각이 뒤로 가 두 번 끝낸 예약이 있어도 목록을 보여준다`() {
        val id = scenario.addBooking("RM-101", "member1", "10:00~12:00")
        clock.stopAt("2027-01-05T11:00:01")
        assertEquals(200, admin().endEarly(id).status)
        clock.stopAt("2027-01-05T11:00:00")
        assertEquals(200, member1.returnEarly(id).status)

        assertEquals("2027-01-05T11:00:00+09:00" to "RETURN_EARLY", bookings(list()).single().let { it["endAt"] to it["earlyEnd"] })
    }

    @Test
    fun `BR-40 BR-45 TC-35 취소와 거절은 관리자가 남긴 사유와 함께 예정 목록에 나온다`() {
        val admin = admin()
        val cancelledByAdmin = scenario.addBooking("RM-101", "member1", "2027-01-11T10:00~2027-01-11T11:00")
        val rejected = scenario.addBooking("RM-102", "member1", "2027-01-12T10:00~2027-01-12T11:00", "PENDING")
        val cancelled = scenario.addBooking("RM-101", "member1", "2027-01-13T10:00~2027-01-13T11:00")
        val responses = listOf(admin.cancelByAdmin(cancelledByAdmin), admin.reject(rejected), member1.cancel(cancelled))
        assertEquals(listOf(200, 200, 200), responses.map { it.status })

        val all = bookings(list())
        assertEquals(listOf("CANCELLED", "REJECTED", "CANCELLED"), all.map { it["status"] })
        assertEquals(listOf("긴급 점검", "전사 행사와 겹침", null), all.map { it["reason"] })
        assertEquals(listOf(null, null, null), all.map { it["earlyEnd"] })

        clock.stopAt("2027-01-11T11:00:00")
        assertEquals(listOf(rejected, cancelled), ids(list()))
        assertEquals(listOf(cancelledByAdmin), ids(list("period=PAST")))
    }

    @Test
    fun `BR-27 BR-40 TC-16 만료가 저장되지 않은 승인 대기는 만료로 보여주고 저장하지 않는다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        val stored = scenario.booking(id)
        clock.stopAt("2027-01-05T10:00:00")

        assertEquals(listOf(id to "EXPIRED"), statuses(list()))
        assertEquals(stored, scenario.booking(id))
        assertEquals(0, jdbc.sql("SELECT count(*) FROM booking_history").query(Int::class.java).single())
    }

    @Test
    fun `BR-46 시작 시각이 같으면 ID순으로 나누고 한 번씩만 보여준다`() {
        val created = List(25) { scenario.addBooking("RM-101", "member1", "10:00~11:00", "CANCELLED") }

        assertEquals(created.take(20), ids(list()))
        assertEquals(created.drop(20), ids(list("page=1")))
        assertEquals(created.slice(6..8), ids(list("page=2&size=3")))
        assertEquals(created, ids(list("size=100")))

        clock.stopAt("2027-01-05T11:00:00")
        assertEquals(created.reversed().take(20), ids(list("period=PAST")))
        assertEquals(created.reversed().drop(20), ids(list("period=PAST&page=1")))
    }

    @ParameterizedTest
    @ValueSource(strings = ["page=1", "page=2147483647&size=100"])
    fun `BR-46 마지막을 넘은 페이지는 비어 있고 전체 건수는 그대로다`(query: String) {
        scenario.addBooking("RM-101", "member1", "10:00~11:00")
        val response = list(query)

        assertEquals(200, response.status) { response.body }
        assertEquals(emptyList<Any>(), ids(response))
        assertEquals(1, response.json["totalCount"])
    }

    @ParameterizedTest
    @CsvSource(
        "size=101, QUERY_LIMIT_EXCEEDED", "size=0, INVALID_REQUEST", "size=-1, INVALID_REQUEST",
        "page=-1, INVALID_REQUEST", "page=1.5, INVALID_REQUEST", "size=many, INVALID_REQUEST",
        "page=2147483648, INVALID_REQUEST", "period=TODAY, INVALID_REQUEST", "period=past, INVALID_REQUEST",
    )
    fun `BR-46 잘못된 조회 조건은 400이다`(query: String, code: String) {
        val response = list(query)

        assertEquals(400, response.status) { response.body }
        assertEquals(code, response.code)
    }

    @Test
    fun `BR-45 BR-46 빈 조건은 기본값으로 본다`() {
        val response = list("period=&page=&size=")

        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("page" to 0, "size" to 20, "totalCount" to 0), response.json - "bookings")
    }

    private fun list(query: String = ""): ApiResponse = member1.get("/api/bookings/me?$query")

    private fun bookings(response: ApiResponse): List<Map<String, Any?>> = JsonPath.read(response.body, "$.bookings")

    private fun ids(response: ApiResponse): List<UUID> =
        bookings(response).map { UUID.fromString(it["id"] as String) }

    private fun admin() = ApiClient(port).apply { login("admin1") }

    private fun statuses(response: ApiResponse): List<Pair<UUID, Any?>> =
        ids(response).zip(bookings(response).map { it["status"] })

    private fun place(id: String): Map<String, Any?> =
        jdbc.sql("""SELECT name AS "placeName", building, floor FROM place WHERE id = '$id'""").query().singleRow()
}
