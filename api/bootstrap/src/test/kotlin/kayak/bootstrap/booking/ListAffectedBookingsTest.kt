package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestClock
import kayak.bootstrap.place.changeSettings
import kayak.bootstrap.place.listOfMaps
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.boot.test.web.server.LocalServerPort
import java.util.UUID

@IntegrationTest
class ListAffectedBookingsTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
) {
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        scenario.addPlace("T-1")
        admin.login("admin1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-27 BR-37 BR-47 TC-37 점검 전후 모두 끝나지 않은 승인 대기와 확정만 시작 시각순으로 나온다`() {
        scenario.addPlace("T-2")
        clock.stopAt("2027-01-05T10:15:00")
        val tomorrow = scenario.addBooking("T-1", "member1", "2027-01-06T10:00~2027-01-06T11:00", "PENDING")
        val mine = scenario.addBooking("T-1", "admin1", "2027-01-06T15:00~2027-01-06T16:00")
        scenario.addBooking("T-1", "member1", "2027-01-06T13:00~2027-01-06T14:00", "CANCELLED")
        scenario.addBooking("T-1", "member1", "08:00~09:00")
        val inUse = scenario.addBooking("T-1", "member1", "09:30~10:30")
        val later = scenario.addBooking("T-1", "member2", "14:00~15:00")
        val expired = scenario.addBooking("T-2", "member2", "10:00~11:00", "PENDING")

        val expected = listOf(inUse to "IN_USE", later to "CONFIRMED", tomorrow to "PENDING", mine to "CONFIRMED")
        assertEquals(expected, bookings(list()).map { UUID.fromString(it["id"] as String) to it["status"] })
        assertEquals(listOf(false, false, false, true), bookings(list()).map { it["bookedByMe"] })
        assertEquals(200, admin.changeSettings("T-1", "status" to "\"MAINTENANCE\"").status)
        assertEquals(expected, bookings(list()).map { UUID.fromString(it["id"] as String) to it["status"] })
        assertEquals(4, list().json["totalCount"])

        assertEquals(emptyList<UUID>(), ids(list(placeId = "T-2")))
        assertEquals("PENDING", scenario.booking(expired)["status"])
    }

    @Test
    fun `BR-47 처리하는 데 필요한 내용과 버전을 보여주고 그 버전으로 취소할 수 있다`() {
        val id = scenario.addBooking("T-1", "member1", "10:00~11:00")

        assertEquals(mapOf("page" to 0, "size" to 20, "totalCount" to 1), list().json - "bookings")
        val expected = mapOf(
            "id" to "$id", "startAt" to "2027-01-05T10:00:00+09:00", "endAt" to "2027-01-05T11:00:00+09:00",
            "bookerName" to "구성원1", "bookedByMe" to false, "title" to "비밀 제목", "purpose" to "비밀 목적",
            "attendeeCount" to 3, "status" to "CONFIRMED", "version" to 0,
        )
        assertEquals(listOf(expected), bookings(list()))

        assertEquals(200, admin.cancelByAdmin(id).status)
        assertEquals(emptyList<UUID>(), ids(list()))
    }

    @ParameterizedTest
    @CsvSource("CONFIRMED, 10:59:59.999999999, 11:00:00", "PENDING, 09:59:59.999999999, 10:00:00")
    fun `BR-10 BR-47 확정은 종료 시각부터 승인 대기는 시작 시각부터 나오지 않는다`(status: String, last: String, first: String) {
        val id = scenario.addBooking("T-1", "member1", "10:00~11:00", status)

        clock.stopAt("2027-01-05T$last")
        assertEquals(listOf(id), ids(list()))
        clock.stopAt("2027-01-05T$first")
        assertEquals(emptyList<UUID>(), ids(list()))
    }

    @Test
    fun `BR-46 페이지가 바뀌어도 한 번씩만 나온다`() {
        val expected = (10..14).map { scenario.addBooking("T-1", "member1", "$it:00~$it:30") }

        val pages = listOf(0, 1, 2).map { list("page=$it&size=2") }
        assertEquals(expected, pages.flatMap { ids(it) })
        assertEquals(listOf(5, 5, 5), pages.map { it.json["totalCount"] })
        assertEquals(200, list("size=100").status)
    }

    @ParameterizedTest
    @CsvSource("size=101, QUERY_LIMIT_EXCEEDED", "size=0, INVALID_REQUEST", "page=-1, INVALID_REQUEST", "page=first, INVALID_REQUEST")
    fun `BR-46 페이지 조건이 틀리면 400이다`(query: String, code: String) {
        assertEquals(400, list(query).status)
        assertEquals(code, list(query).code)
    }

    @Test
    fun `BR-01 BR-47 TC-27 관리자만 조회할 수 있고 없는 장소는 404다`() {
        assertEquals(401, ApiClient(port).get(path("T-1")).status)
        val member = ApiClient(port).apply { login("member1") }
        for (placeId in listOf("T-1", "T-999")) {
            assertEquals(403, member.get(path(placeId)).status)
            assertEquals("ADMIN_REQUIRED", member.get(path(placeId)).code)
        }
        assertEquals(404, list(placeId = "T-999").status)
        assertEquals("PLACE_NOT_FOUND", list(placeId = "T-999").code)
    }

    private fun list(query: String = "", placeId: String = "T-1"): ApiResponse = admin.get("${path(placeId)}?$query")

    private fun bookings(response: ApiResponse) = listOfMaps(response, "bookings")

    private fun ids(response: ApiResponse): List<UUID> = bookings(response).map { UUID.fromString(it["id"] as String) }

    private fun path(placeId: String) = "/api/admin/places/$placeId/affected-bookings"
}
