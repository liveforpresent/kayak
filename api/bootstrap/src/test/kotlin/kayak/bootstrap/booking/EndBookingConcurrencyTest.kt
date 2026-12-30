package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestClock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** member1이 예약자이고 admin1과 admin2가 처리한다. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class EndBookingConcurrencyTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
) {
    private val booker = ApiClient(port)
    private val admin = ApiClient(port)
    private val admin2 = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        mapOf("member1" to booker, "admin1" to admin, "admin2" to admin2).forEach { (loginId, client) ->
            client.login(loginId)
            // 동시에 보내는 요청이 CSRF 쿠키를 새로 받지 않도록 미리 받아 둔다.
            client.get("/api/auth/me")
        }
    }

    @AfterEach
    fun clean() = scenario.clean()

    @RepeatedTest(5)
    fun `BR-34 BR-41 BR-42 TC-03 본인 취소와 승인이 동시에 들어오면 취소가 남는다`(output: CapturedOutput) {
        val pending = pending()

        val (cancel, approval) = sendTogether(listOf({ booker.cancel(pending) }, { admin.approve(pending) }))

        assertEquals(200, cancel.status) { cancel.body }
        assertTrue(approval.status == 200 || approval.code == "VERSION_MISMATCH") { approval.body }
        assertEquals("CANCELLED", scenario.booking(pending)["status"])
        assertNoLockFailure(output)
    }

    @Test
    fun `BR-34 BR-41 TC-03 처리 중인 승인을 기다린 취소는 확정을 취소한다`() {
        val pending = pending()
        lateinit var approval: CompletableFuture<ApiResponse>
        lateinit var cancel: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            // 승인이 이력을 저장하는 순간에 멈추도록 처리자의 외래 키 검사를 막는다.
            other.run("SELECT 1 FROM member WHERE login_id = 'admin1' FOR UPDATE")
            approval = CompletableFuture.supplyAsync { admin.approve(pending) }
            scenario.awaitLockWaits(1)
            cancel = CompletableFuture.supplyAsync { booker.cancel(pending) }
            scenario.awaitLockWaits(2)
        }

        assertEquals(listOf(200, 200), listOf(approval, cancel).map { it.join().status })
        assertEquals("CANCELLED" to 2L, scenario.booking(pending).let { it["status"] to it["version"] })
        assertEquals(listOf("""{"status": "CONFIRMED"}"""), before("CANCEL"))
    }

    @Test
    fun `BR-34 BR-41 BR-42 TC-03 취소된 예약을 기다리던 승인이 되살리지 않는다`() {
        val pending = pending()
        lateinit var approval: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM place WHERE id = 'RM-102' FOR NO KEY UPDATE")
            approval = CompletableFuture.supplyAsync { admin.approve(pending) }
            scenario.awaitLockWaits()
            assertEquals(200, booker.cancel(pending).status)
        }

        assertEquals("VERSION_MISMATCH", approval.join().code) { approval.join().body }
        assertEquals("CANCELLED", scenario.booking(pending)["status"])
    }

    @Test
    fun `BR-10 BR-34 BR-36 예약 잠금을 기다리는 동안 시작 시각이 되면 취소할 수 없다`() {
        val id = confirmed()
        for (request in listOf<(UUID) -> ApiResponse>({ booker.cancel(it) }, { admin.cancelByAdmin(it) })) {
            clock.stopAt("2027-01-05T09:59:59")
            val response = whileLocked(id, request) { clock.stopAt("2027-01-05T10:00:01") }
            assertEquals("INVALID_BOOKING_STATUS", response.code) { response.body }
        }
        assertEquals("CONFIRMED", scenario.booking(id)["status"])
    }

    @Test
    fun `BR-10 BR-35 BR-36 종료 시각은 예약 잠금을 기다린 뒤의 시각으로 정한다`() {
        val requests = mapOf("05" to { id: UUID -> booker.returnEarly(id) }, "06" to { id: UUID -> admin.endEarly(id) })
        for ((day, request) in requests) {
            val id = scenario.addBooking("RM-101", "member1", "2027-01-${day}T10:00~2027-01-${day}T12:00")
            clock.stopAt("2027-01-${day}T10:59:59")
            val response = whileLocked(id, request) { clock.stopAt("2027-01-${day}T11:00:01") }
            assertEquals("2027-01-${day}T11:30:00+09:00", response.json["endAt"]) { response.body }
        }
    }

    @RepeatedTest(5)
    fun `BR-36 BR-41 BR-42 두 관리자가 동시에 취소하면 한 명만 성공한다`(output: CapturedOutput) {
        val id = confirmed()

        val responses = sendTogether(listOf({ admin.cancelByAdmin(id) }, { admin2.cancelByAdmin(id) }))

        assertEquals(listOf<Any?>(null, "VERSION_MISMATCH"), responses.sortedBy { it.status }.map { it.code })
        assertEquals(1, before("CANCEL").size)
        assertNoLockFailure(output)
    }

    @RepeatedTest(5)
    fun `BR-35 BR-36 BR-41 조기 반납과 조기 종료가 동시에 들어오면 하나만 성공한다`(output: CapturedOutput) {
        val id = confirmed()
        clock.stopAt("2027-01-05T10:40:00")

        val (returned, ended) = sendTogether(listOf({ booker.returnEarly(id) }, { admin.endEarly(id) }))

        val codes = returned.code to ended.code
        assertTrue(codes == (null to "VERSION_MISMATCH") || codes == ("END_TIME_UNCHANGED" to null)) { "$codes" }
        assertEquals(1, before("RETURN_EARLY").size + before("END_EARLY").size)
        assertNoLockFailure(output)
    }

    private fun pending() = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")

    private fun confirmed() = scenario.addBooking("RM-101", "member1", "10:00~12:00")

    /** 다른 요청이 예약을 잠근 동안 보낸 [request]가 기다리는 사이에 [action]을 실행한다. */
    private fun whileLocked(id: UUID, request: (UUID) -> ApiResponse, action: () -> Unit): ApiResponse {
        lateinit var response: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM booking WHERE id = '$id' FOR NO KEY UPDATE")
            response = CompletableFuture.supplyAsync { request(id) }
            scenario.awaitLockWaits()
            action()
        }
        return response.join()
    }

    private fun before(action: String): List<String> =
        jdbc.sql("SELECT before::text FROM booking_history WHERE action = :action").param("action", action)
            .query(String::class.java).list().filterNotNull()

    private fun assertNoLockFailure(output: CapturedOutput) =
        assertFalse("40P01" in output.all || "잠금을 얻지 못함" in output.all || "제약에 걸렸습니다" in output.all)
}
