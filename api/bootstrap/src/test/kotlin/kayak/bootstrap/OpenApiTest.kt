package kayak.bootstrap

import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort

@IntegrationTest
class OpenApiTest(@LocalServerPort port: Int) {
    private val client = ApiClient(port)

    @Test
    fun `BR-01 API 명세는 로그인한 사용자에게만 보여준다`() {
        assertEquals(401, client.get("/api/docs").status)

        client.login("member1")
        assertEquals(200, client.get("/api/docs").status)
        assertEquals(404, client.get("/swagger-ui/index.html").status)
    }

    @Test
    fun `조회 조건은 쿼리 파라미터로 나오고 로그인한 사용자는 파라미터로 나오지 않는다`() {
        client.login("member1")
        val docs = client.get("/api/docs").body

        val conditions: List<String> = JsonPath.read(docs, "$.paths['/api/places'].get.parameters[*].name")
        assertEquals(setOf("building", "floor", "attendeeCount", "amenities"), conditions.toSet())
        val mine: List<String> = JsonPath.read(docs, "$.paths['/api/bookings/me'].get.parameters[*].name")
        assertEquals(setOf("period", "page", "size"), mine.toSet())
        val schedule: List<String> = JsonPath.read(docs, "$.paths['/api/places/{id}/schedule'].get.parameters[*].name")
        assertEquals(setOf("id", "startDate", "endDate", "includeInactive"), schedule.toSet())
        val available: List<String> = JsonPath.read(docs, "$.paths['/api/places/available'].get.parameters[?(@.required == true)].name")
        assertEquals(setOf("startAt", "endAt"), available.toSet())
        val times: List<String> =
            JsonPath.read(docs, "$.paths['/api/places/{id}/available-times'].get.parameters[?(@.required == true)].name")
        assertEquals(setOf("id", "date", "durationMinutes"), times.toSet())
        val pending: List<String> = JsonPath.read(docs, "$.paths['/api/admin/bookings/pending'].get.parameters[*].name")
        assertEquals(setOf("page", "size"), pending.toSet())
        val affected: List<String> =
            JsonPath.read(docs, "$.paths['/api/admin/places/{id}/affected-bookings'].get.parameters[*].name")
        assertEquals(setOf("id", "page", "size"), affected.toSet())
        val me: Map<String, Any?> = JsonPath.read(docs, "$.paths['/api/auth/me'].get")
        assertEquals(null, me["parameters"])
    }

    @Test
    fun `BR-04 응답마다 항목이 다르면 명세에서도 따로 나온다`() {
        client.login("member1")
        val docs = client.get("/api/docs").body

        fun fields(schema: String): Set<String> =
            JsonPath.read<Map<String, Any?>>(docs, "$.components.schemas['$schema'].properties").keys
        assertEquals(setOf("startAt", "endAt", "bookerName", "details"), fields("ScheduledBooking"))
        assertEquals(true, "placeName" in fields("Booking"))
        assertEquals(fields("Place") - "version", fields("AvailablePlace"))
        assertEquals(true, "bookedByMe" in fields("PendingBooking"))
        assertEquals(true, fields("Booking").containsAll(setOf("reason", "earlyEnd")))
        assertEquals(fields("Booking") + setOf("bookerName", "bookedByMe"), fields("GetBookingResponse"))
        val required: List<String> = JsonPath.read(docs, "$.components.schemas['RejectBookingRequest'].required")
        assertEquals(setOf("expectedVersion", "reason"), required.toSet())
        val optional = fields("ChangeBookingRequest") -
            JsonPath.read<List<String>>(docs, "$.components.schemas['ChangeBookingRequest'].required").toSet()
        assertEquals(setOf("reapprovalConfirmed"), optional)
        // null은 24시간이나 제한 없음을 뜻하므로 빠뜨린 것과 구분한다.
        val settings: List<String> = JsonPath.read(docs, "$.components.schemas['ChangePlaceSettingsRequest'].required")
        assertEquals(fields("ChangePlaceSettingsRequest"), settings.toSet())
    }
}
