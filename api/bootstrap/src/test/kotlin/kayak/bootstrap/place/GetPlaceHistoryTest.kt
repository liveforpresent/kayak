package kayak.bootstrap.place

import kayak.bootstrap.ApiClient
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestClock
import kayak.bootstrap.booking.BookingScenario
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort

@IntegrationTest
class GetPlaceHistoryTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
) {
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        scenario.addPlace("T-1")
        scenario.addPlace("T-2")
        admin.login("admin1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-08 BR-40 그 장소의 변경만 최신순으로 보여주고 시각이 같으면 나중에 바꾼 것이 앞에 온다`() {
        assertEquals(emptyList<Any>(), changes("T-1"))
        clock.stopAt("2027-01-05T10:00:00")
        for ((version, capacity) in listOf(5, 6, 7).withIndex()) {
            if (version == 2) clock.stopAt("2027-01-05T11:00:00")
            val response = admin.changeSettings("T-1", "capacity" to "$capacity", "expectedVersion" to "$version")
            assertEquals(200, response.status) { response.body }
        }
        assertEquals(200, admin.changeSettings("T-2", "capacity" to "1").status)

        assertEquals(listOf(7, 6, 5).map { mapOf("capacity" to it) }, changes("T-1").map { it["after"] })
        assertEquals(listOf(6, 5, 10).map { mapOf("capacity" to it) }, changes("T-1").map { it["before"] })
        val times = listOf("2027-01-05T11:00:00+09:00", "2027-01-05T10:00:00+09:00", "2027-01-05T10:00:00+09:00")
        assertEquals(times, changes("T-1").map { it["changedAt"] })
    }

    @Test
    fun `BR-01 BR-40 TC-27 관리자만 볼 수 있고 없는 장소는 404다`() {
        assertEquals(401, ApiClient(port).get(path("T-1")).status)
        val member = ApiClient(port).apply { login("member1") }
        for (placeId in listOf("T-1", "T-999")) {
            assertEquals(403, member.get(path(placeId)).status)
            assertEquals("ADMIN_REQUIRED", member.get(path(placeId)).code)
        }
        assertEquals(404, admin.get(path("T-999")).status)
        assertEquals("PLACE_NOT_FOUND", admin.get(path("T-999")).code)
    }

    private fun changes(placeId: String) = listOfMaps(admin.get(path(placeId)), "changes")

    private fun path(placeId: String) = "/api/admin/places/$placeId/history"
}
