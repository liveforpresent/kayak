package kayak.bootstrap.booking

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
import org.springframework.context.ApplicationContext
import java.util.UUID

@IntegrationTest
class GetBookingTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val context: ApplicationContext,
) {
    private val booker = ApiClient(port)
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        booker.login("member1")
        admin.login("admin1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-04 BR-43 TC-27 예약자와 관리자는 전체 내용을 본다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")

        val expected = mapOf(
            "id" to "$id", "placeId" to "RM-102", "placeName" to "제우스 (대회의실)", "building" to "본관", "floor" to 3,
            "startAt" to "2027-01-05T10:00:00+09:00", "endAt" to "2027-01-05T11:00:00+09:00",
            "bookerName" to "구성원1", "bookedByMe" to true, "title" to "비밀 제목", "purpose" to "비밀 목적",
            "attendeeCount" to 3, "status" to "PENDING", "reason" to null, "earlyEnd" to null,
            "createdAt" to "2027-01-04T09:00:00+09:00", "version" to 0,
        )
        assertEquals(expected, booker.booking(id))
        assertEquals(expected + ("bookedByMe" to false), admin.booking(id))
        val own = scenario.addBooking("RM-301", "admin1", "10:00~11:00")
        assertEquals("관리자1" to true, admin.booking(own).let { it["bookerName"] to it["bookedByMe"] })
    }

    @Test
    fun `BR-42 BR-43 버전 불일치로 실패하면 다시 조회해 바뀐 내용과 버전으로 승인한다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        assertEquals(200, booker.change(id, "RM-102", "10:00~11:00", "attendeeCount" to "5").status)
        assertEquals("VERSION_MISMATCH", admin.approve(id).code)

        val latest = admin.booking(id)
        assertEquals(5 to 1, latest["attendeeCount"] to latest["version"])
        assertEquals(200, admin.approve(id, 1).status)
        assertEquals("CONFIRMED" to 2, booker.booking(id).let { it["status"] to it["version"] })
    }

    @ParameterizedTest
    @CsvSource(
        "PENDING, 09:59:59.999999999, PENDING", "PENDING, 10:00:00, EXPIRED",
        "CONFIRMED, 09:59:59.999999999, CONFIRMED", "CONFIRMED, 10:00:00, IN_USE",
        "CONFIRMED, 10:59:59.999999999, IN_USE", "CONFIRMED, 11:00:00, ENDED", "CANCELLED, 10:30:00, CANCELLED",
    )
    fun `BR-10 BR-27 BR-39 조회한 시각의 상태를 보여준다`(stored: String, now: String, shown: String) {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", stored)

        clock.stopAt("2027-01-05T$now")

        assertEquals(shown, booker.booking(id)["status"])
    }

    @Test
    fun `BR-27 BR-40 TC-16 만료를 저장하기 전에는 상태만 만료로 보이고 이력은 저장한 뒤에 나타난다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-05T10:00:00")

        assertEquals("EXPIRED" to 0, booker.booking(id).let { it["status"] to it["version"] })
        assertEquals("PENDING", scenario.booking(id)["status"])
        assertEquals(emptyList<Any>(), booker.changes(id))

        context.expirePending()

        assertEquals("EXPIRED" to 1, booker.booking(id).let { it["status"] to it["version"] })
        assertEquals(listOf("EXPIRE"), booker.changes(id).map { it["action"] })
    }

    @Test
    fun `BR-26 BR-36 BR-40 처리 결과와 사유와 실제 종료 시각을 보여준다`() {
        val rejected = scenario.addBooking("RM-102", "member1", "12:00~13:00", "PENDING")
        val cancelled = scenario.addBooking("RM-101", "member1", "13:00~14:00")
        val cancelledByBooker = scenario.addBooking("RM-101", "member1", "16:00~17:00")
        val ended = scenario.addBooking("RM-101", "member1", "10:00~12:00")
        val returned = scenario.addBooking("RM-301", "member1", "14:00~16:00")
        assertEquals(200, admin.reject(rejected).status)
        assertEquals(200, admin.cancelByAdmin(cancelled).status)
        assertEquals(200, booker.cancel(cancelledByBooker).status)
        clock.stopAt("2027-01-05T10:40:00")
        assertEquals(200, admin.endEarly(ended).status)
        clock.stopAt("2027-01-05T14:40:00")
        assertEquals(200, booker.returnEarly(returned).status)

        fun result(id: UUID) = booker.booking(id).let { listOf(it["status"], it["reason"], it["earlyEnd"], it["endAt"]) }
        assertEquals(listOf("REJECTED", "전사 행사와 겹침", null, "2027-01-05T13:00:00+09:00"), result(rejected))
        assertEquals(listOf("CANCELLED", "긴급 점검", null, "2027-01-05T14:00:00+09:00"), result(cancelled))
        assertEquals(listOf("CANCELLED", null, null, "2027-01-05T17:00:00+09:00"), result(cancelledByBooker))
        assertEquals(listOf("ENDED", "긴급 점검", "END_EARLY", "2027-01-05T11:00:00+09:00"), result(ended))
        assertEquals(listOf("IN_USE", null, "RETURN_EARLY", "2027-01-05T15:00:00+09:00"), result(returned))
    }

    @ParameterizedTest
    @CsvSource("PENDING, 09:00:00", "CONFIRMED, 09:00:00", "CONFIRMED, 10:30:00", "CANCELLED, 09:00:00", "EXPIRED, 10:30:00")
    fun `BR-04 BR-40 BR-43 TC-27 TC-38 구성원이 타인의 상세와 이력을 조회하면 상태와 관계없이 같은 403이다`(status: String, now: String) {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", status)
        clock.stopAt("2027-01-05T$now")
        val other = ApiClient(port).apply { login("member2") }

        val expected = """{"detail":"예약자와 관리자만 볼 수 있습니다.","status":403,"title":"Forbidden","code":"NOT_BOOKER"}"""
        for (path in listOf(path(id), "${path(id)}/history")) {
            assertEquals(expected, other.get(path).body)
            assertEquals(401, ApiClient(port).get(path).status)
        }
    }

    @Test
    fun `BR-43 없는 예약 ID는 404, 형식이 틀린 예약 ID는 400이다`() {
        for (suffix in listOf("", "/history")) {
            val none = booker.get(path(UUID(0, 1)) + suffix)
            assertEquals(404 to "BOOKING_NOT_FOUND", none.status to none.code)
            val malformed = booker.get("/api/bookings/1$suffix")
            assertEquals(400 to "INVALID_REQUEST", malformed.status to malformed.code)
        }
    }

    private fun path(id: UUID) = "/api/bookings/$id"
}

fun ApiClient.booking(id: UUID): Map<String, Any?> = ok(get("/api/bookings/$id")).json

/** 예약 이력. 최신순이다. */
@Suppress("UNCHECKED_CAST")
fun ApiClient.changes(id: UUID): List<Map<String, Any?>> =
    ok(get("/api/bookings/$id/history")).json["changes"] as List<Map<String, Any?>>

private fun ok(response: ApiResponse): ApiResponse = response.also { assertEquals(200, it.status) { it.body } }
