package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestClock
import kayak.bootstrap.place.changeSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import java.util.UUID
import java.util.concurrent.CompletableFuture

@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class ChangeBookingConcurrencyTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
) {
    private val member1 = ApiClient(port)
    private val member1InOtherWindow = ApiClient(port)
    private val member2 = ApiClient(port)
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        val clients = listOf(member1 to "member1", member1InOtherWindow to "member1", member2 to "member2", admin to "admin1")
        for ((client, loginId) in clients) {
            client.login(loginId)
            // 동시에 보내는 요청이 CSRF 쿠키를 새로 받지 않도록 미리 받아 둔다.
            client.get("/api/auth/me")
        }
    }

    @AfterEach
    fun clean() = scenario.clean()

    @RepeatedTest(10)
    fun `BR-12 BR-31 BR-41 TC-04 서로의 장소로 동시에 옮기면 둘 다 거절하고 시간까지 옮기면 둘 다 성공한다`(output: CapturedOutput) {
        val first = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        val second = scenario.addBooking("RM-301", "member2", "10:00~11:00")
        fun swap(time: String) = sendTogether(
            listOf({ member1.change(first, "RM-301", time) }, { member2.change(second, "RM-101", time) }),
        )

        assertEquals(List(2) { "PLACE_TIME_OVERLAP" }, swap("10:00~11:00").map { it.code })
        assertEquals(listOf("RM-101", "RM-301"), listOf(first, second).map { scenario.booking(it)["place_id"] })

        assertEquals(listOf(200, 200), swap("14:00~15:00").map { it.status })
        assertEquals(listOf("RM-301", "RM-101"), listOf(first, second).map { scenario.booking(it)["place_id"] })
        assertNoLockFailure(output)
    }

    @RepeatedTest(5)
    fun `BR-21 BR-31 BR-41 TC-19 같은 사람의 변경과 신청이 같은 시간이면 하나만 성공한다`(output: CapturedOutput) {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")

        val (change, booking) = sendTogether(
            listOf(
                { member1.change(id, "RM-101", "14:00~15:00") },
                { member1InOtherWindow.book("RM-301", "14:00~15:00") },
            ),
        )

        assertEquals(1, listOf(change, booking).count { it.code == "BOOKER_TIME_OVERLAP" }) { change.body + booking.body }
        assertEquals(1, listOf(change, booking).count { it.status in 200..201 })
        val startAt = (scenario.booking(id)["start_at"] as java.sql.Timestamp).toInstant()
        assertEquals(instant(if (change.status == 200) "14:00" else "10:00"), startAt)
        assertNoLockFailure(output)
    }

    @RepeatedTest(5)
    fun `BR-12 BR-31 BR-41 다른 사람의 변경과 신청이 같은 장소와 시간이면 하나만 성공한다`(output: CapturedOutput) {
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")

        val responses = sendTogether(
            listOf({ member1.change(id, "RM-301", "14:00~15:00") }, { member2.book("RM-301", "14:30~15:30") }),
        )

        assertEquals(1, responses.count { it.code == "PLACE_TIME_OVERLAP" }) { responses.joinToString { it.body } }
        assertEquals(1, responses.count { it.status in 200..201 })
        assertNoLockFailure(output)
    }

    @RepeatedTest(5)
    fun `BR-41 BR-42 같은 화면을 본 변경과 승인이 동시에 들어오면 하나만 성공한다`(output: CapturedOutput) {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")

        val responses = sendTogether(
            listOf({ member1.change(id, "RM-102", "14:00~15:00") }, { admin.approve(id) }),
        )

        assertEquals(1, responses.count { it.code == "VERSION_MISMATCH" }) { responses.joinToString { it.body } }
        assertEquals(1, responses.count { it.status == 200 })
        assertEquals(1L, scenario.booking(id)["version"])
        assertNoLockFailure(output)
    }

    @ParameterizedTest
    @CsvSource("14:00, 10:00~11:00, START_TIME_PASSED", "10:00, 14:00~15:00, INVALID_BOOKING_STATUS")
    fun `BR-10 BR-13 BR-29 BR-32 TC-05 기다린 뒤의 시각으로 시작 시각을 검사한다`(startAt: String, time: String, code: String) {
        val id = scenario.addBooking("RM-101", "member1", "$startAt~${startAt.take(2).toInt() + 1}:00")
        for (locked in listOf("place WHERE id = 'RM-101'", "booking WHERE id = '$id'")) {
            clock.stopAt("2027-01-05T09:59:59")
            val change = whileLocked("SELECT 1 FROM $locked FOR NO KEY UPDATE", { member1.change(id, "RM-101", time) }) {
                clock.stopAt("2027-01-05T10:00:01")
            }
            assertEquals(code, change.code) { change.body }
        }
        assertEquals(0L, scenario.booking(id)["version"])
    }

    @Test
    fun `BR-37 BR-38 BR-41 TC-18 점검 전환을 기다린 인원 변경은 거절한다`() {
        scenario.addPlace("T-1")
        val id = scenario.addBooking("T-1", "member1", "10:00~11:00")
        lateinit var change: CompletableFuture<ApiResponse>
        // 이력을 저장하지 못하게 막아 점검 전환을 커밋 직전에 멈춘다.
        val maintenance = whileLocked("LOCK TABLE place_history IN SHARE MODE", ::startMaintenance) {
            change = CompletableFuture.supplyAsync { changeAttendees(id) }
            scenario.awaitLockWaits(2)
        }

        assertEquals(200, maintenance.status) { maintenance.body }
        assertEquals("PLACE_IN_MAINTENANCE", change.join().code) { change.join().body }
        assertEquals(3, scenario.booking(id)["attendee_count"])
    }

    @Test
    fun `BR-37 BR-38 BR-41 TC-18 점검 전환은 처리 중인 인원 변경을 기다린다`() {
        scenario.addPlace("T-1")
        val id = scenario.addBooking("T-1", "member1", "10:00~11:00")
        lateinit var maintenance: CompletableFuture<ApiResponse>
        // 이력을 저장하지 못하게 막아 변경을 커밋 직전에 멈춘다.
        val change = whileLocked("LOCK TABLE booking_history IN SHARE MODE", { changeAttendees(id) }) {
            maintenance = CompletableFuture.supplyAsync(::startMaintenance)
            scenario.awaitLockWaits(2)
        }

        assertEquals(200, change.status) { change.body }
        assertEquals(200, maintenance.join().status) { maintenance.join().body }
        assertEquals(4, scenario.booking(id)["attendee_count"])
    }

    private fun startMaintenance() = admin.changeSettings("T-1", "status" to "\"MAINTENANCE\"")

    private fun changeAttendees(id: UUID) = member1.change(id, "T-1", "10:00~11:00", "attendeeCount" to "4")

    /** 다른 트랜잭션이 [lock]을 잡은 동안 보낸 [request]가 기다리는 사이에 [action]을 실행한다. */
    private fun whileLocked(lock: String, request: () -> ApiResponse, action: () -> Unit): ApiResponse {
        lateinit var response: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run(lock)
            response = CompletableFuture.supplyAsync(request)
            scenario.awaitLockWaits()
            action()
        }
        return response.join()
    }

    private fun assertNoLockFailure(output: CapturedOutput) =
        assertFalse("40P01" in output.all || "잠금을 얻지 못함" in output.all || "제약에 걸렸습니다" in output.all)
}
