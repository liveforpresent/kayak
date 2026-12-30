package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestClock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.ApplicationContext

@IntegrationTest
class GetBookingHistoryTest(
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
    fun `BR-33 BR-40 바뀐 항목의 전후 값을 최신순으로 예약자와 관리자에게 똑같이 보여준다`() {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        assertEquals(emptyList<Any>(), booker.changes(id))

        ok(booker.change(id, "RM-102", "14:00~15:30", "attendeeCount" to "5", "reapprovalConfirmed" to "true"))
        clock.stopAt("2027-01-04T10:00:00")
        ok(admin.approve(id, 1))
        clock.stopAt("2027-01-04T11:00:01")
        ok(admin.cancelByAdmin(id, 2))

        val expected = listOf(
            change("관리자1", "2027-01-04T11:00:01", "CANCEL", status("CONFIRMED"), status("CANCELLED"), "긴급 점검"),
            change("관리자1", "2027-01-04T10:00:00", "APPROVE", status("PENDING"), status("CONFIRMED")),
            change(
                "구성원1", "2027-01-04T09:00:00", "CHANGE",
                before = mapOf(
                    "placeId" to "RM-101", "startAt" to "2027-01-05T10:00:00+09:00", "endAt" to "2027-01-05T11:00:00+09:00",
                    "attendeeCount" to 3, "status" to "CONFIRMED",
                ),
                after = mapOf(
                    "placeId" to "RM-102", "startAt" to "2027-01-05T14:00:00+09:00", "endAt" to "2027-01-05T15:30:00+09:00",
                    "attendeeCount" to 5, "status" to "PENDING",
                ),
            ),
        )
        assertEquals(expected, booker.changes(id))
        assertEquals(expected, admin.changes(id))
    }

    @Test
    fun `BR-26 BR-34 BR-35 BR-36 BR-40 거절, 취소, 조기 반납, 조기 종료를 구분해 보여준다`() {
        val rejected = scenario.addBooking("RM-102", "member1", "12:00~13:00", "PENDING")
        val cancelled = scenario.addBooking("RM-101", "member1", "13:00~14:00")
        val returned = scenario.addBooking("RM-301", "member1", "14:00~16:00")
        val ended = scenario.addBooking("RM-101", "member1", "10:00~12:00")
        ok(admin.reject(rejected))
        ok(booker.cancel(cancelled))
        clock.stopAt("2027-01-05T10:40:00")
        ok(admin.endEarly(ended))
        clock.stopAt("2027-01-05T14:40:00")
        ok(booker.returnEarly(returned))

        val monday = "2027-01-04T09:00:00"
        val expected = mapOf(
            rejected to change("관리자1", monday, "REJECT", status("PENDING"), status("REJECTED"), "전사 행사와 겹침"),
            cancelled to change("구성원1", monday, "CANCEL", status("CONFIRMED"), status("CANCELLED")),
            returned to change("구성원1", "2027-01-05T14:40:00", "RETURN_EARLY", endAt("16:00"), endAt("15:00")),
            ended to change("관리자1", "2027-01-05T10:40:00", "END_EARLY", endAt("12:00"), endAt("11:00"), "긴급 점검"),
        )
        for ((id, change) in expected) assertEquals(listOf(change), booker.changes(id))
    }

    @Test
    fun `BR-27 BR-40 만료는 늦게 저장해도 처리자 없이 시작 시각으로 보여준다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-05T09:59:59")
        ok(booker.change(id, "RM-102", "10:00~11:00", "title" to "\"새 제목\""))
        clock.stopAt("2027-01-05T10:07:00")
        context.expirePending()

        val expected = listOf(
            change(null, "2027-01-05T10:00:00", "EXPIRE", status("PENDING"), status("EXPIRED")),
            change("구성원1", "2027-01-05T09:59:59", "CHANGE", mapOf("title" to "비밀 제목"), mapOf("title" to "새 제목")),
        )
        assertEquals(expected, booker.changes(id))
    }

    @Test
    fun `BR-40 시각이 같으면 나중에 바꾼 것이 앞에 온다`() {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")

        for ((version, title) in listOf("하나", "둘", "셋").withIndex()) {
            ok(booker.change(id, "RM-101", "10:00~11:00", "title" to "\"$title\"", "expectedVersion" to "$version"))
        }

        assertEquals(listOf("셋", "둘", "하나").map { mapOf("title" to it) }, booker.changes(id).map { it["after"] })
    }

    @Test
    fun `BR-40 TC-27 관리자도 본인 예약의 이력을 본다`() {
        val id = scenario.addBooking("RM-301", "admin1", "10:00~11:00")
        ok(admin.cancel(id))

        assertEquals(listOf("관리자1" to "CANCEL"), admin.changes(id).map { it["actorName"] to it["action"] })
    }

    private fun ok(response: ApiResponse) = assertEquals(200, response.status) { response.body }

    private fun status(value: String) = mapOf("status" to value)

    private fun endAt(time: String) = mapOf("endAt" to "2027-01-05T$time:00+09:00")

    private fun change(
        actorName: String?,
        at: String,
        action: String,
        before: Map<String, Any?>,
        after: Map<String, Any?>,
        reason: String? = null,
    ) = mapOf(
        "actorName" to actorName, "changedAt" to "$at+09:00", "action" to action, "reason" to reason,
        "before" to before, "after" to after,
    )
}
