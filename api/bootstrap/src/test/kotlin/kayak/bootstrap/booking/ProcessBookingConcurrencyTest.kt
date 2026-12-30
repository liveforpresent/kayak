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
import org.springframework.context.ApplicationContext
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** RM-102에 member1의 10:00~11:00 승인 대기가 있고 admin1이 처리한다. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class ProcessBookingConcurrencyTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
    private val context: ApplicationContext,
) {
    private val clients = listOf("member1", "member2", "admin1", "admin2").associateWith { ApiClient(port) }
    private val admin = clients.getValue("admin1")

    @BeforeEach
    fun prepare() {
        scenario.start()
        clients.forEach { (loginId, client) ->
            client.login(loginId)
            // 동시에 보내는 요청이 CSRF 쿠키를 새로 받지 않도록 미리 받아 둔다.
            client.get("/api/auth/me")
        }
    }

    @AfterEach
    fun clean() = scenario.clean()

    @ParameterizedTest
    @CsvSource("member2, RM-102, PLACE_TIME_OVERLAP", "member1, RM-101, BOOKER_TIME_OVERLAP")
    fun `BR-25 BR-27 BR-41 TC-01 시작 직전에 검사를 통과한 승인이 끝나기 전의 신청은 거절한다`(
        loginId: String,
        placeId: String,
        code: String,
    ) {
        val pending = pending()
        clock.stopAt("2027-01-05T09:59:59")
        lateinit var booking: CompletableFuture<ApiResponse>
        val approval = approveSlowly(pending) {
            clock.stopAt("2027-01-05T10:00:00")
            booking = CompletableFuture.supplyAsync { clients.getValue(loginId).book(placeId, "10:30~11:30") }
            scenario.awaitLockWaits(2)
        }

        assertEquals(200, approval.status) { approval.body }
        assertEquals(code, booking.join().code) { booking.join().body }
        assertEquals("CONFIRMED", scenario.booking(pending)["status"])
    }

    @ParameterizedTest
    @CsvSource("member2, RM-102", "member1, RM-101")
    fun `BR-10 BR-25 BR-27 TC-01 기다리는 동안 시작 시각이 되면 승인을 거절하고 신청을 받는다`(loginId: String, placeId: String) {
        val pending = pending()
        clock.stopAt("2027-01-05T09:59:59")
        lateinit var approval: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM place WHERE id = 'RM-102' FOR NO KEY UPDATE")
            approval = CompletableFuture.supplyAsync { admin.approve(pending) }
            scenario.awaitLockWaits()
            clock.stopAt("2027-01-05T10:00:00")
        }

        assertEquals("INVALID_BOOKING_STATUS", approval.join().code) { approval.join().body }
        assertEquals(201, clients.getValue(loginId).book(placeId, "10:30~11:30").status)
    }

    @ParameterizedTest
    @CsvSource("member2, RM-102", "member1, RM-101")
    fun `BR-12 BR-21 BR-41 TC-01 신청이 먼저 처리되면 기다리던 승인을 거절한다`(loginId: String, placeId: String) {
        val pending = pending()
        clock.stopAt("2027-01-05T09:59:59")
        lateinit var booking: CompletableFuture<ApiResponse>
        lateinit var approval: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM booking WHERE id = '$pending' FOR NO KEY UPDATE")
            booking = CompletableFuture.supplyAsync { clients.getValue(loginId).book(placeId, "10:30~11:30") }
            scenario.awaitLockWaits(1)
            approval = CompletableFuture.supplyAsync { admin.approve(pending) }
            scenario.awaitLockWaits(2)
            clock.stopAt("2027-01-05T10:00:00")
        }

        assertEquals(201, booking.join().status) { booking.join().body }
        assertEquals("VERSION_MISMATCH", approval.join().code) { approval.join().body }
        assertEquals("EXPIRED", scenario.booking(pending)["status"])
    }

    @Test
    fun `BR-10 BR-25 BR-26 BR-27 예약 잠금을 기다리는 동안 시작 시각이 되면 승인도 거절도 할 수 없다`() {
        val requests = listOf<(UUID) -> ApiResponse>({ admin.approve(it) }, { admin.reject(it) })
        val pending = pending()
        for (request in requests) {
            clock.stopAt("2027-01-05T09:59:59")
            lateinit var response: CompletableFuture<ApiResponse>
            scenario.inOtherTransaction { other ->
                // 예약을 잠갔다가 바꾸지 않고 되돌린 요청. 버전이 그대로라 시각으로만 막을 수 있다.
                other.run("SELECT 1 FROM booking WHERE id = '$pending' FOR NO KEY UPDATE")
                response = CompletableFuture.supplyAsync { request(pending) }
                scenario.awaitLockWaits()
                clock.stopAt("2027-01-05T10:00:00")
            }
            assertEquals("INVALID_BOOKING_STATUS", response.join().code) { response.join().body }
        }
        assertEquals("PENDING", scenario.booking(pending)["status"])
    }

    @RepeatedTest(5)
    fun `BR-26 BR-41 BR-42 두 관리자가 승인과 거절을 동시에 하면 하나만 성공한다`(output: CapturedOutput) {
        val pending = pending()

        val responses = sendTogether(listOf({ admin.approve(pending) }, { clients.getValue("admin2").reject(pending) }))

        assertEquals(listOf(200, 409), responses.map { it.status }.sorted()) { responses.joinToString("\n") { it.body } }
        assertEquals("VERSION_MISMATCH", responses.single { it.status == 409 }.code)
        assertEquals(if (responses[0].status == 200) "CONFIRMED" else "REJECTED", scenario.booking(pending)["status"])
        assertEquals(1, processors().size)
        assertNoLockFailure(output)
    }

    @RepeatedTest(5)
    fun `BR-24 BR-40 BR-41 TC-12 두 관리자가 서로의 예약을 동시에 승인해도 교착이 없다`(output: CapturedOutput) {
        val ofAdmin1 = scenario.addBooking("RM-102", "admin1", "10:00~11:00", "PENDING")
        val ofAdmin2 = scenario.addBooking("RM-102", "admin2", "11:00~12:00", "PENDING")
        val admin2 = clients.getValue("admin2")

        val responses = sendTogether(
            listOf(
                { admin.approve(ofAdmin2) },
                { admin2.approve(ofAdmin1) },
                { admin.book("RM-102", "14:00~15:00") },
                { admin2.book("RM-102", "15:00~16:00") },
            ),
        )

        assertEquals(listOf(200, 200, 201, 201), responses.map { it.status }) { responses.joinToString("\n") { it.body } }
        assertEquals(mapOf(ofAdmin1 to "admin2", ofAdmin2 to "admin1"), processors())
        assertNoLockFailure(output)
    }

    @Test
    fun `BR-27 BR-41 TC-02 처리 중인 승인을 만료로 덮어쓰지 않는다`() {
        val pending = pending()
        clock.stopAt("2027-01-05T09:59:59")

        val approval = approveSlowly(pending) {
            clock.stopAt("2027-01-05T10:00:00")
            context.expirePending()
        }
        context.expirePending()

        assertEquals(200, approval.status) { approval.body }
        assertEquals("CONFIRMED", scenario.booking(pending)["status"])
        assertEquals(mapOf<Any?, Any?>(pending to "admin1"), processors())
    }

    @Test
    fun `BR-27 BR-41 TC-02 처리 중인 변경을 만료로 덮어쓰지 않는다`() {
        val pending = pending()
        clock.stopAt("2027-01-05T09:59:59")
        lateinit var change: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            // 이력을 저장하지 못하게 막아 검사를 통과한 변경을 커밋 직전에 멈춘다.
            other.run("LOCK TABLE booking_history IN SHARE MODE")
            change = CompletableFuture.supplyAsync { clients.getValue("member1").change(pending, "RM-102", "14:00~15:00") }
            scenario.awaitLockWaits()
            clock.stopAt("2027-01-05T10:00:00")
            context.expirePending()
        }
        assertEquals(200, change.join().status) { change.join().body }
        context.expirePending()

        assertEquals("PENDING" to 1L, scenario.booking(pending).let { it["status"] to it["version"] })
        assertEquals(mapOf<Any?, Any?>(pending to "member1"), processors())
    }

    @ParameterizedTest
    @CsvSource("0", "1")
    fun `BR-25 BR-41 BR-42 TC-15 장소 잠금을 기다리는 동안 장소가 바뀐 예약은 승인하지 않는다`(expectedVersion: Long) {
        val pending = pending()
        lateinit var approval: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM place WHERE id = 'RM-102' FOR NO KEY UPDATE")
            approval = CompletableFuture.supplyAsync { admin.approve(pending, expectedVersion) }
            scenario.awaitLockWaits()
            assertEquals(200, clients.getValue("member1").change(pending, "RM-301", "10:00~11:00").status)
        }

        assertEquals("VERSION_MISMATCH", approval.join().code) { approval.join().body }
        assertEquals("RM-301" to "CONFIRMED", scenario.booking(pending).let { it["place_id"] to it["status"] })
    }

    @Test
    fun `BR-25 BR-37 BR-41 TC-18 점검 전환을 기다린 승인은 거절한다`() {
        scenario.addPlace("T-1")
        val pending = scenario.addBooking("T-1", "member1", "10:00~11:00", "PENDING")
        lateinit var approval: CompletableFuture<ApiResponse>
        lateinit var maintenance: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            // 이력을 저장하지 못하게 막아 점검 전환을 커밋 직전에 멈춘다.
            other.run("LOCK TABLE place_history IN SHARE MODE")
            maintenance = CompletableFuture.supplyAsync(::startMaintenance)
            scenario.awaitLockWaits()
            approval = CompletableFuture.supplyAsync { admin.approve(pending) }
            scenario.awaitLockWaits(2)
        }

        assertEquals(200, maintenance.join().status) { maintenance.join().body }
        assertEquals("PLACE_IN_MAINTENANCE", approval.join().code) { approval.join().body }
        assertEquals("PENDING", scenario.booking(pending)["status"])
    }

    @Test
    fun `BR-25 BR-37 BR-41 TC-18 점검 전환은 처리 중인 승인을 기다린다`() {
        scenario.addPlace("T-1")
        val pending = scenario.addBooking("T-1", "member1", "10:00~11:00", "PENDING")
        lateinit var maintenance: CompletableFuture<ApiResponse>
        val approval = approveSlowly(pending) {
            maintenance = CompletableFuture.supplyAsync(::startMaintenance)
            scenario.awaitLockWaits(2)
        }

        assertEquals(200, approval.status) { approval.body }
        assertEquals(200, maintenance.join().status) { maintenance.join().body }
        assertEquals("CONFIRMED", scenario.booking(pending)["status"])
    }

    private fun startMaintenance() =
        clients.getValue("admin2").changeSettings("T-1", "status" to "\"MAINTENANCE\"")

    /** 승인이 시각을 읽고 이력을 저장하는 순간에 멈춘 동안 [action]을 실행한다. 처리자의 외래 키 검사를 막아서 멈춘다. */
    private fun approveSlowly(bookingId: UUID, action: () -> Unit): ApiResponse {
        lateinit var approval: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM member WHERE login_id = 'admin1' FOR UPDATE")
            approval = CompletableFuture.supplyAsync { admin.approve(bookingId) }
            scenario.awaitLockWaits()
            action()
        }
        return approval.join()
    }

    private fun pending() = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")

    /** 이력이 있는 예약과 그 처리자. */
    private fun processors(): Map<Any?, Any?> =
        jdbc.sql("SELECT h.booking_id, m.login_id FROM booking_history h LEFT JOIN member m ON m.id = h.actor_id")
            .query().listOfRows().associate { it["booking_id"] to it["login_id"] }

    private fun assertNoLockFailure(output: CapturedOutput) =
        assertFalse("40P01" in output.all || "잠금을 얻지 못함" in output.all || "제약에 걸렸습니다" in output.all)
}
