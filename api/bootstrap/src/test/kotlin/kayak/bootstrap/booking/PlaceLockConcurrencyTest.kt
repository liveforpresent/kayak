package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

@IntegrationTest
class PlaceLockConcurrencyTest(@LocalServerPort private val port: Int, private val scenario: BookingScenario) {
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

    @Test
    fun `BR-41 TC-39 한 장소에 신청이 밀려도 DB 연결을 모두 차지하지 않아 조회는 바로 응답한다`() {
        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            lateinit var bookings: List<CompletableFuture<ApiResponse>>
            scenario.inOtherTransaction { other ->
                other.run("SELECT 1 FROM place WHERE id = 'RM-101' FOR NO KEY UPDATE")
                bookings = List(20) { CompletableFuture.supplyAsync({ member1.book("RM-101", "10:00~11:00") }, executor) }
                scenario.awaitLockWaits(LIMIT)

                val responses = listOf("/api/places", "/api/bookings/me").map { member2.get(it) }

                assertEquals(listOf(200, 200), responses.map { it.status })
                // 신청이 아직 밀려 있을 때 응답했고, 한도보다 많이 DB에 들어가지 않았다.
                assertEquals(LIMIT, scenario.lockWaits())
            }

            // 막힌 것이 풀리면 기다리던 신청도 차례로 처리되고, 503 없이 한 건만 성공한다.
            val statuses = bookings.map { it.join() }.groupingBy { it.status }.eachCount()
            assertEquals(mapOf(201 to 1, 409 to 19), statuses)
            assertEquals(1, scenario.bookings().size)
        }
    }

    private companion object {
        /** application.yaml의 `limited-concurrency.limit` */
        const val LIMIT = 6
    }
}
