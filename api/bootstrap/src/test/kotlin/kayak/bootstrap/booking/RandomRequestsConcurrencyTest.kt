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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.ApplicationContext
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/** 구성원 4명이 장소 4곳에 8개 스레드에서 요청을 섞어 보낸다. 요청하는 동안 시각도 09:30에서 12:30까지 흐른다. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class RandomRequestsConcurrencyTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
    private val context: ApplicationContext,
) {
    private val sent = AtomicInteger()
    private val succeeded = ConcurrentHashMap<String, AtomicInteger>()

    @BeforeEach
    fun prepare() {
        scenario.start()
        scenario.addPlace("T-1", maxBookingMinutes = 90)
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-12 BR-20 BR-21 BR-40 BR-41 TC-14 무작위 요청이 겹쳐도 규칙을 지키고 교착이 없다`(output: CapturedOutput) {
        val clients = (0..<THREADS).map { index ->
            ApiClient(port).apply {
                login(MEMBERS[index % MEMBERS.size])
                get("/api/auth/me")
            }
        }
        Executors.newFixedThreadPool(THREADS).use { executor ->
            clients.mapIndexed { index, client ->
                val loginId = MEMBERS[index % MEMBERS.size]
                CompletableFuture.runAsync({ sendRandomRequests(client, loginId, Random(SEED + index)) }, executor)
            }.forEach { it.join() }
        }
        context.expirePending()

        val message = "시드 $SEED, 성공 $succeeded"
        assertEquals(setOf("신청", "변경", "승인", "취소"), succeeded.keys.toSet()) { message }
        assertFalse("40P01" in output.all || "잠금을 얻지 못함" in output.all || "제약에 걸렸습니다" in output.all) { message }
        assertEquals(emptyList<Any>(), changedWithoutHistory()) { message }
        assertTrue(longestConsecutive().all { (placeId, minutes) -> minutes <= MAX_MINUTES.getValue(placeId) }) {
            "$message, ${longestConsecutive()}"
        }
    }

    private fun sendRandomRequests(client: ApiClient, loginId: String, random: Random) = repeat(REQUESTS) {
        advanceClock()
        when (random.nextInt(10)) {
            in 0..3 -> count("신청", client.book(place(random), time(random)))
            in 4..6 -> ownBooking(loginId, random)?.let { (id, version) ->
                val changes = arrayOf("expectedVersion" to "$version", "reapprovalConfirmed" to "true")
                count("변경", client.change(id, place(random), time(random), *changes))
            }
            7 -> pendingBooking(random)?.let { (id, version) -> count("승인", client.approve(id, version)) }
            8 -> ownBooking(loginId, random)?.let { (id, _) -> count("취소", client.cancel(id)) }
            else -> context.expirePending()
        }
    }

    /** 요청 수에 맞춰 시각을 앞으로만 옮긴다. */
    private fun advanceClock() = synchronized(clock) {
        val seconds = 9 * 3600 + 1800 + sent.incrementAndGet() * 3 * 3600 / (THREADS * REQUESTS)
        clock.stopAt("2027-01-05T%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60))
    }

    private fun count(name: String, response: ApiResponse) {
        check(response.status < 500) { "시드 $SEED: $name ${response.status} ${response.body}" }
        if (response.status in 200..201) succeeded.computeIfAbsent(name) { AtomicInteger() }.incrementAndGet()
    }

    private fun place(random: Random) = MAX_MINUTES.keys.random(random)

    /** 09:00부터 16:00 사이에 시작하는 30분이나 60분. */
    private fun time(random: Random): String {
        val start = 18 + random.nextInt(15)
        return listOf(start, start + 1 + random.nextInt(2)).joinToString("~") { "%02d:%02d".format(it / 2, it % 2 * 30) }
    }

    /** 같은 계정으로 요청하는 다른 스레드도 같은 예약을 고를 수 있다. */
    private fun ownBooking(loginId: String, random: Random): Pair<UUID, Long>? =
        pick("status IN ('PENDING', 'CONFIRMED') AND booker_id = (SELECT id FROM member WHERE login_id = '$loginId')", random)

    private fun pendingBooking(random: Random): Pair<UUID, Long>? = pick("status = 'PENDING'", random)

    private fun pick(condition: String, random: Random): Pair<UUID, Long>? =
        jdbc.sql("SELECT id, version FROM booking WHERE $condition ORDER BY id").query().listOfRows()
            .randomOrNull(random)?.let { it["id"] as UUID to it["version"] as Long }

    /** 저장할 때마다 버전이 하나씩 오르므로 이력 수와 같아야 한다. */
    private fun changedWithoutHistory(): List<Any> = jdbc.sql(
        "SELECT id FROM booking b WHERE version <> (SELECT count(*) FROM booking_history h WHERE h.booking_id = b.id)",
    ).query().listOfRows()

    /** 같은 사람이 같은 장소에 빈틈없이 이어서 예약한 시간(분). */
    private fun longestConsecutive(): List<Pair<String, Long>> = jdbc.sql(
        """
        SELECT place_id, extract(epoch FROM upper(r) - lower(r))::bigint / 60 AS minutes
        FROM (SELECT place_id, booker_id, unnest(range_agg(tstzrange(start_at, end_at))) AS r
              FROM booking WHERE status IN ('PENDING', 'CONFIRMED') GROUP BY place_id, booker_id) AS merged
        """,
    ).query().listOfRows().map { it["place_id"] as String to it["minutes"] as Long }

    private companion object {
        const val SEED = 20270105
        const val THREADS = 8
        const val REQUESTS = 60
        val MEMBERS = listOf("member1", "member2", "admin1", "admin2")
        val MAX_MINUTES = mapOf("RM-101" to 120L, "RM-102" to 240L, "RM-301" to 180L, "T-1" to 90L)
    }
}
