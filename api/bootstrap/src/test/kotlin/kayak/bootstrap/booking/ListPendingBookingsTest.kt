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
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID

@IntegrationTest
class ListPendingBookingsTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
) {
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        admin.login("admin1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-28 승인할지 판단하는 데 필요한 내용을 보여준다`() {
        val created = ApiClient(port).apply { login("member1") }.book("RM-102", "10:00~11:00").json

        val response = list()

        assertEquals(200, response.status) { response.body }
        assertEquals(mapOf("page" to 0, "size" to 20, "totalCount" to 1), response.json - "bookings")
        val place = jdbc.sql("SELECT name AS \"placeName\", building, floor FROM place WHERE id = 'RM-102'").query().singleRow()
        val expected = created - "status" + place + mapOf("bookerName" to "구성원1", "bookedByMe" to false)
        assertEquals(listOf(expected), bookings(response))
    }

    @Test
    fun `BR-28 시작 시각이 빠른 순이고 승인 대기만 나온다`() {
        scenario.addPlace("T-1")
        val later = scenario.addBooking("RM-102", "member1", "2027-01-06T10:00~2027-01-06T11:00", "PENDING")
        val sooner = scenario.addBooking("T-1", "member2", "10:00~11:00", "PENDING")
        listOf("CONFIRMED", "REJECTED", "CANCELLED", "EXPIRED").forEachIndexed { index, status ->
            scenario.addBooking("RM-102", "member2", "${12 + index}:00~${12 + index}:30", status)
        }

        assertEquals(listOf(sooner, later), ids(list()))
    }

    @Test
    fun `BR-10 BR-28 TC-23 시작 시각이 같으면 같은 초 안에서도 먼저 신청한 예약이 앞에 온다`() {
        scenario.addPlace("T-1")
        jdbc.sql("UPDATE place SET requires_approval = true WHERE id = 'T-1'").update()
        val member1 = ApiClient(port).apply { login("member1") }
        val member2 = ApiClient(port).apply { login("member2") }

        clock.stopAt("2027-01-04T09:00:00.900")
        val second = member1.book("T-1", "10:00~11:00")
        // ID는 나중에 만들어 더 크지만 신청 시각은 더 빠르다.
        clock.stopAt("2027-01-04T09:00:00.100")
        val first = member2.book("RM-102", "10:00~11:00")

        assertEquals(listOf(first, second).map { UUID.fromString(it.json["id"] as String) }, ids(list()))
    }

    @Test
    fun `BR-27 BR-28 TC-16 시작 시각 정각부터 목록에 나오지 않는다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")

        clock.stopAt("2027-01-05T09:59:59.999999999")
        assertEquals(listOf(id), ids(list()))

        clock.stopAt("2027-01-05T10:00:00")
        assertEquals(emptyList<UUID>(), ids(list()))
        assertEquals(0, list().json["totalCount"])
        assertEquals("PENDING", scenario.booking(id)["status"])
    }

    @Test
    fun `BR-24 BR-28 모든 관리자에게 같은 목록을 보여주고 본인 예약을 구분한다`() {
        val id = scenario.addBooking("RM-102", "admin1", "10:00~11:00", "PENDING")
        val admin2 = ApiClient(port).apply { login("admin2") }

        assertEquals(listOf(id), ids(list()))
        assertEquals(listOf(id), ids(admin2.get(PATH)))
        assertEquals(true, bookings(list()).single()["bookedByMe"])
        assertEquals(false, bookings(admin2.get(PATH)).single()["bookedByMe"])
    }

    @Test
    fun `BR-46 신청 시각까지 같으면 ID순이고 페이지가 바뀌어도 한 번씩만 나온다`() {
        val places = (1..5).map { "T-$it" }.onEach { scenario.addPlace(it) }
        val booked = places.map { scenario.addBooking(it, "member1", "10:00~11:00", "CANCELLED") }
        // 저장한 순서와 ID순이 다르도록 마지막 예약에 가장 작은 ID를 준다. 한 사람의 겹친 예약은 제약에 걸리므로 예약자를 나눈다.
        val smallest = UUID(0, 1)
        jdbc.sql("UPDATE booking SET id = :new WHERE id = :old").param("new", smallest).param("old", booked.last()).update()
        val members = listOf("member1", "member2", "admin1", "admin2")
        val expected = listOf(smallest) + booked.take(3)
        expected.zip(members).forEach { (id, loginId) ->
            jdbc.sql(
                "UPDATE booking SET status = 'PENDING', booker_id = (SELECT id FROM member WHERE login_id = :m) WHERE id = :id",
            ).param("m", loginId).param("id", id).update()
        }

        val pages = listOf(0, 1).map { list("page=$it&size=2") }
        assertEquals(expected, pages.flatMap { ids(it) })
        assertEquals(listOf(4, 4), pages.map { it.json["totalCount"] })
        assertEquals(emptyList<UUID>(), ids(list("page=2&size=2")))
        assertEquals(200, list("size=100").status)
    }

    @ParameterizedTest
    @CsvSource(
        "size=101, QUERY_LIMIT_EXCEEDED", "size=0, INVALID_REQUEST", "page=-1, INVALID_REQUEST", "page=first, INVALID_REQUEST",
    )
    fun `BR-46 페이지 조건이 틀리면 400이다`(query: String, code: String) {
        val response = list(query)

        assertEquals(400, response.status) { response.body }
        assertEquals(code, response.code)
    }

    @Test
    fun `BR-01 BR-28 TC-27 관리자만 조회할 수 있다`() {
        assertEquals(401, ApiClient(port).get(PATH).status)
        val member = ApiClient(port).apply { login("member1") }.get(PATH)
        assertEquals(403, member.status)
        assertEquals("ADMIN_REQUIRED", member.code)
    }

    private fun list(query: String = ""): ApiResponse = admin.get("$PATH?$query")

    private fun bookings(response: ApiResponse): List<Map<String, Any?>> = JsonPath.read(response.body, "$.bookings")

    private fun ids(response: ApiResponse): List<UUID> = bookings(response).map { UUID.fromString(it["id"] as String) }

    private companion object {
        const val PATH = "/api/admin/bookings/pending"
    }
}
