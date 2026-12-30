package kayak.bootstrap.place

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestClock
import kayak.bootstrap.booking.BookingScenario
import kayak.bootstrap.booking.book
import kayak.bootstrap.booking.run
import kayak.bootstrap.booking.sendTogether
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort
import java.util.concurrent.CompletableFuture

@IntegrationTest
class ChangePlaceSettingsConcurrencyTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
) {
    private val admin1 = ApiClient(port)
    private val admin2 = ApiClient(port)
    private val member = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        scenario.addPlace("T-1")
        for ((client, loginId) in listOf(admin1 to "admin1", admin2 to "admin2", member to "member1")) {
            client.login(loginId)
            // 동시에 보내는 요청이 CSRF 쿠키를 새로 받지 않도록 미리 받아 둔다.
            client.get("/api/auth/me")
        }
    }

    @AfterEach
    fun clean() = scenario.clean()

    @RepeatedTest(5)
    fun `BR-08 BR-42 같은 설정을 본 두 관리자가 동시에 바꾸면 하나만 성공한다`() {
        val responses = sendTogether(
            listOf(
                { admin1.changeSettings("T-1", "capacity" to "5") },
                { admin2.changeSettings("T-1", "maxBookingMinutes" to "60") },
            ),
        )

        assertEquals(1, responses.count { it.status == 200 }) { responses.joinToString { it.body } }
        assertEquals(1, responses.count { it.code == "VERSION_MISMATCH" })
        assertEquals(1, listOfMaps(admin1.get("/api/admin/places/T-1/history"), "changes").size)
    }

    @Test
    fun `BR-37 BR-41 점검 전환을 기다린 신청은 거절한다`() {
        lateinit var booking: CompletableFuture<ApiResponse>
        // 이력을 저장하지 못하게 막아 앞선 요청을 커밋 직전에 멈춘다.
        val maintenance = whileLocked("LOCK TABLE place_history IN SHARE MODE", ::startMaintenance) {
            booking = CompletableFuture.supplyAsync { member.book("T-1", "10:00~11:00") }
        }

        assertEquals(200, maintenance.status) { maintenance.body }
        assertEquals("PLACE_IN_MAINTENANCE", booking.join().code) { booking.join().body }
        assertEquals(0, scenario.bookings().size)
    }

    @Test
    fun `BR-10 BR-37 BR-41 점검 전환보다 먼저 처리된 신청은 있던 예약으로 남고 이력에는 기다린 뒤의 시각이 남는다`() {
        clock.stopAt("2027-01-04T09:00:00")
        lateinit var maintenance: CompletableFuture<ApiResponse>
        // 예약을 저장하지 못하게 막아 장소를 잠근 채 멈춘다.
        val booking = whileLocked("LOCK TABLE booking IN SHARE MODE", { member.book("T-1", "10:00~11:00") }) {
            maintenance = CompletableFuture.supplyAsync(::startMaintenance)
            scenario.awaitLockWaits(2)
            clock.stopAt("2027-01-04T09:00:05")
        }

        assertEquals(201, booking.status) { booking.body }
        assertEquals(200, maintenance.join().status) { maintenance.join().body }
        assertEquals("CONFIRMED", scenario.bookings().single()["status"])
        val change = listOfMaps(admin1.get("/api/admin/places/T-1/history"), "changes").single()
        assertEquals("2027-01-04T09:00:05+09:00", change["changedAt"])
    }

    private fun startMaintenance() = admin1.changeSettings("T-1", "status" to "\"MAINTENANCE\"")

    /** 다른 트랜잭션이 [lock]을 잡아 [first]가 멈춘 동안 [second]를 보내고, 둘 다 기다리는 것을 확인한다. */
    private fun whileLocked(lock: String, first: () -> ApiResponse, second: () -> Unit): ApiResponse {
        lateinit var response: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            other.run(lock)
            response = CompletableFuture.supplyAsync(first)
            scenario.awaitLockWaits()
            second()
            scenario.awaitLockWaits(2)
        }
        return response.join()
    }
}
