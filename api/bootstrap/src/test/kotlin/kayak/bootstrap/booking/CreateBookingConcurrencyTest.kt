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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import java.util.concurrent.CompletableFuture

@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class CreateBookingConcurrencyTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
) {
    private val member1 = ApiClient(port)
    private val member2 = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        member1.login("member1")
        member2.login("member2")
        // 동시에 보내는 요청이 CSRF 쿠키를 새로 받지 않도록 미리 받아 둔다.
        member1.get("/api/auth/me")
        member2.get("/api/auth/me")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @RepeatedTest(5)
    fun `BR-21 BR-41 TC-11 한 사람이 여러 장소를 동시에 신청하면 한 건만 성공한다`(output: CapturedOutput) {
        val places = (1..10).map { "T-$it" }
        places.forEach { scenario.addPlace(it) }

        val responses = sendTogether(places.map { { member1.book(it, "10:00~11:00") } })

        assertOneSucceeds(responses, "BOOKER_TIME_OVERLAP", output)
    }

    @RepeatedTest(5)
    fun `BR-12 BR-41 두 사람이 같은 시간을 동시에 신청하면 한 건만 성공한다`(output: CapturedOutput) {
        val responses = sendTogether(listOf({ member1.book("RM-101", "10:00~11:00") }, { member2.book("RM-101", "10:30~11:30") }))

        assertOneSucceeds(responses, "PLACE_TIME_OVERLAP", output)
    }

    @RepeatedTest(5)
    fun `BR-20 BR-41 이어진 시간을 동시에 신청해도 합산한다`(output: CapturedOutput) {
        val responses = sendTogether(listOf({ member1.book("RM-101", "10:00~12:00") }, { member1.book("RM-101", "12:00~13:00") }))

        assertOneSucceeds(responses, "CONSECUTIVE_DURATION_EXCEEDED", output)
    }

    @Test
    fun `BR-41 서로 다른 사람이 서로 다른 장소를 동시에 신청하면 모두 성공한다`() {
        val responses = sendTogether(listOf({ member1.book("RM-101", "10:00~11:00") }, { member2.book("RM-301", "10:00~11:00") }))

        assertEquals(listOf(201, 201), responses.map { it.status })
    }

    @Test
    fun `BR-10 BR-14 TC-05 앞선 요청을 기다렸으면 기다린 뒤의 시각으로 판단한다`() {
        clock.stopAt("2027-01-05T09:59:59")
        lateinit var responses: List<CompletableFuture<ApiResponse>>
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM place WHERE id IN ('RM-101', 'RM-102') FOR NO KEY UPDATE")
            responses = listOf(
                CompletableFuture.supplyAsync { member1.book("RM-101", "10:00~11:00") },
                CompletableFuture.supplyAsync { member2.book("RM-102", "10:00~11:00") },
            )
            scenario.awaitLockWaits(2)
            clock.stopAt("2027-01-05T10:00:01")
        }

        val (immediate, needsApproval) = responses.map { it.join() }
        assertEquals("IN_USE", immediate.json["status"]) { immediate.body }
        assertEquals("2027-01-05T10:00:01+09:00", immediate.json["createdAt"])
        assertEquals("START_TIME_PASSED", needsApproval.code)
    }

    @Test
    fun `BR-12 BR-27 BR-41 처리 중인 승인을 기다렸다가 그 결과로 판단한다`() {
        val pending = scenario.addBooking("RM-102", "member2", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-05T10:00:01")
        lateinit var response: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { approval ->
            // 09:59:59에 검사를 통과한 승인이 아직 커밋되지 않았다.
            approval.run("UPDATE booking SET status = 'CONFIRMED', version = version + 1 WHERE id = '$pending'")
            response = CompletableFuture.supplyAsync { member1.book("RM-102", "10:30~11:30") }
            scenario.awaitLockWaits()
            approval.commit()
        }

        assertEquals("PLACE_TIME_OVERLAP", response.join().code)
        assertEquals("CONFIRMED", scenario.booking(pending)["status"])
    }

    @ParameterizedTest
    @CsvSource("RM-101, member2, PLACE_TIME_OVERLAP, ex_booking_place", "RM-301, member1, BOOKER_TIME_OVERLAP, ex_booking_booker")
    fun `BR-12 BR-21 TC-17 사전 검사가 놓친 겹침은 DB 제약이 막고 같은 이유로 알린다`(
        placeId: String,
        loginId: String,
        code: String,
        constraint: String,
        output: CapturedOutput,
    ) {
        lateinit var response: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            // 잠금 절차를 지키지 않은 저장. 커밋 전이라 사전 검사에는 보이지 않는다.
            other.insertBooking(placeId, loginId, "10:00~11:00")
            response = CompletableFuture.supplyAsync { member1.book("RM-101", "10:30~11:30") }
            scenario.awaitLockWaits()
            other.commit()
        }

        assertEquals(409, response.join().status) { response.join().body }
        assertEquals(code, response.join().code)
        assertFalse("ex_booking" in response.join().body)
        assertTrue("$constraint 제약에 걸렸습니다" in output.all)
        assertEquals(1, scenario.bookings().size)
    }

    @Test
    fun `BR-41 TC-17 잠금을 3초 넘게 기다리면 503이고 저장하지 않는다`(output: CapturedOutput) {
        lateinit var response: ApiResponse
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM place WHERE id = 'RM-101' FOR NO KEY UPDATE")
            response = member1.book("RM-101", "10:00~11:00")
        }

        assertUnavailable(response, output)
    }

    @Test
    fun `BR-41 TC-17 교착이 나면 503이고 저장하지 않는다`(output: CapturedOutput) {
        lateinit var response: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            // 잠금 순서를 거꾸로 해서 교착을 만든다. 먼저 기다린 신청이 교착을 먼저 확인하므로 신청이 취소된다.
            other.run("SELECT 1 FROM place WHERE id = 'RM-101' FOR NO KEY UPDATE")
            response = CompletableFuture.supplyAsync { member1.book("RM-101", "10:00~11:00") }
            scenario.awaitLockWaits()
            other.run("SELECT 1 FROM member WHERE login_id = 'member1' FOR NO KEY UPDATE")
        }

        assertUnavailable(response.join(), output)
        assertTrue("40P01" in output.all)
    }

    @Test
    fun `BR-41 TC-17 저장하는 쿼리가 취소되면 503이고 저장하지 않는다`(output: CapturedOutput) {
        lateinit var response: CompletableFuture<ApiResponse>
        scenario.inOtherTransaction { other ->
            // 커밋하지 않은 겹치는 예약을 두어 신청의 INSERT가 기다리게 한다.
            other.insertBooking("RM-101", "member2", "10:00~11:00")
            response = CompletableFuture.supplyAsync { member1.book("RM-101", "10:30~11:30") }
            scenario.awaitLockWaits()
            scenario.cancelLockWaits()
            response.join()
        }

        assertUnavailable(response.join(), output, "쿼리가 시간을 넘김")
    }

    private fun assertUnavailable(response: ApiResponse, output: CapturedOutput, log: String = "잠금을 얻지 못함") {
        assertEquals(503, response.status) { response.body }
        assertEquals("TEMPORARILY_UNAVAILABLE", response.code)
        assertEquals(0, scenario.bookings().size)
        assertTrue(log in output.all)
    }

    /** 나머지는 DB 제약이나 교착이 아니라 사전 검사에서 걸려야 한다. */
    private fun assertOneSucceeds(responses: List<ApiResponse>, code: String, output: CapturedOutput) {
        assertEquals(1, responses.count { it.status == 201 }) { responses.joinToString("\n") { it.body } }
        assertEquals(setOf<Any?>(code), responses.filter { it.status != 201 }.map { it.code }.toSet())
        assertEquals(1, scenario.bookings().size)
        assertFalse("23P01" in output.all || "40P01" in output.all || "제약에 걸렸습니다" in output.all)
    }
}
