package kayak.bootstrap.place

import com.jayway.jsonpath.JsonPath
import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.web.server.LocalServerPort
import java.net.URI

@IntegrationTest
class PlaceSearchTest(@LocalServerPort port: Int) {
    private val client = ApiClient(port)

    @BeforeEach
    fun login() {
        client.login("member1")
    }

    @Test
    fun `BR-05 조건이 없으면 점검 중인 장소를 포함해 모든 장소를 ID순으로 보여준다`() {
        val response = search("")

        assertEquals(200, response.status)
        assertEquals(listOf("RM-101", "RM-102", "RM-201", "RM-202", "RM-301"), ids(response))
        val places: List<Map<String, Any?>> = JsonPath.read(response.body, "$.places")
        val maintenance = mapOf(
            "id" to "RM-202",
            "name" to "아테나",
            "building" to "본관",
            "floor" to 5,
            "capacity" to 8,
            "amenities" to listOf("MONITOR", "WHITEBOARD"),
            "operatingHours" to mapOf("start" to "09:00", "end" to "19:00"),
            "maxBookingMinutes" to null,
            "requiresApproval" to false,
            "status" to "MAINTENANCE",
            "note" to "음향 장비 교체 작업 중",
            "version" to null,
        )
        assertEquals(maintenance, places[3])
        assertEquals(mapOf("start" to "00:00", "end" to "24:00"), places[2]["operatingHours"])
        assertEquals(null, places[4]["operatingHours"])
        assertEquals(180, places[4]["maxBookingMinutes"])
    }

    @Test
    fun `BR-08 BR-42 설정을 바꿀 수 있는 관리자에게만 버전을 보여준다`() {
        val versions = JsonPath.read<List<Any?>>(search("").body, "$.places[*].version")
        assertEquals(List(5) { null }, versions)

        client.login("admin1")
        assertEquals(List(5) { 0 }, JsonPath.read<List<Any?>>(search("").body, "$.places[*].version"))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "building=본관&attendeeCount=6&amenities=MONITOR|RM-101 RM-202",
            "building=별관|RM-301",
            "building=없는 건물|''",
            "floor=3|RM-101 RM-102",
            "floor=3&building=별관|''",
            "attendeeCount=20|RM-102",
            "attendeeCount=21|''",
            "amenities=MONITOR&amenities=VIDEO_CONF|RM-101 RM-301",
            "amenities=MONITOR,WHITEBOARD|RM-101 RM-202",
            "amenities=UNKNOWN|''",
            "building=&floor=&attendeeCount=&amenities=|RM-101 RM-102 RM-201 RM-202 RM-301",
        ],
    )
    fun `BR-05 고른 조건을 모두 만족하는 장소만 보여준다`(query: String, expected: String) {
        val response = search(query)

        assertEquals(200, response.status)
        assertEquals(expected, ids(response).joinToString(" "))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "attendeeCount=0", "attendeeCount=-1", "attendeeCount=many", "floor=third",
            "building=%00", "amenities=A%00B", "amenities=MONITOR&amenities=A%00",
        ],
    )
    fun `BR-05 형식이 틀렸거나 1명 미만이거나 NUL 문자가 있는 조건은 400이다`(query: String) {
        val response = search(query)

        assertEquals(400, response.status)
        assertEquals("INVALID_REQUEST", response.code)
    }

    private fun search(query: String): ApiResponse =
        client.get(URI("/api/places?${query.replace(" ", "%20")}").toASCIIString())

    private fun ids(response: ApiResponse): List<String> = JsonPath.read(response.body, "$.places[*].id")
}
