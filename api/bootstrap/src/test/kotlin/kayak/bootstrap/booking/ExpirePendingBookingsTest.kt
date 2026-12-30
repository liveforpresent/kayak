package kayak.bootstrap.booking

import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.SqlRecorder
import kayak.bootstrap.TestClock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.context.ApplicationContext
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.config.ScheduledTaskHolder

/** 1분마다 실행하는 만료 정리. 테스트에서는 저절로 실행되지 않으므로 등록된 작업을 직접 실행한다. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class ExpirePendingBookingsTest(
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
    private val sql: SqlRecorder,
    private val context: ApplicationContext,
) {
    @BeforeEach
    fun prepare() = scenario.start()

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-27 BR-40 시작 시각이 지난 승인 대기를 모두 만료하고 이력에 시작 시각을 남긴다`() {
        val nine = scenario.addBooking("RM-102", "member1", "09:00~10:00", "PENDING")
        val ten = scenario.addBooking("RM-102", "member2", "10:00~11:00", "PENDING")
        val halfPast = scenario.addBooking("RM-102", "member1", "11:00~12:00", "PENDING")
        val confirmed = scenario.addBooking("RM-101", "member1", "08:00~09:00", "CONFIRMED")
        clock.stopAt("2027-01-05T10:07:00")

        context.expirePending()
        context.expirePending()

        val stored = listOf(nine, ten, halfPast, confirmed).map { scenario.booking(it) }
        assertEquals(listOf("EXPIRED", "EXPIRED", "PENDING", "CONFIRMED"), stored.map { it["status"] })
        assertEquals(listOf(1L, 1L, 0L, 0L), stored.map { it["version"] })
        val histories = jdbc.sql(
            """
            SELECT booking_id, actor_id, action, reason, to_char(occurred_at AT TIME ZONE 'Asia/Seoul', 'HH24:MI') AS at
            FROM booking_history ORDER BY occurred_at
            """,
        ).query().listOfRows()
        val expected = listOf(nine to "09:00", ten to "10:00").map { (id, at) ->
            mapOf("booking_id" to id, "actor_id" to null, "action" to "EXPIRE", "reason" to null, "at" to at)
        }
        assertEquals(expected, histories)
    }

    @Test
    fun `BR-10 BR-27 시작 시각 정각부터 만료한다`() {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")

        clock.stopAt("2027-01-05T09:59:59.999999999")
        context.expirePending()
        assertEquals("PENDING", scenario.booking(id)["status"])

        clock.stopAt("2027-01-05T10:00:00")
        context.expirePending()
        assertEquals("EXPIRED", scenario.booking(id)["status"])
    }

    @Test
    fun `BR-27 BR-41 다른 요청이 잠근 예약은 기다리지 않고 건너뛴다`() {
        val locked = scenario.addBooking("RM-102", "member1", "09:00~10:00", "PENDING")
        val free = scenario.addBooking("RM-102", "member2", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-05T10:07:00")

        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM booking WHERE id = '$locked' FOR NO KEY UPDATE")
            context.expirePending()
            assertEquals(listOf("PENDING", "EXPIRED"), listOf(locked, free).map { scenario.booking(it)["status"] })
        }

        val statements = sql.record { context.expirePending() }
        assertEquals("EXPIRED", scenario.booking(locked)["status"])
        assertTrue(statements.any { Regex(" for no key update of \\w+ skip locked").containsMatchIn(it) }) { statements.joinToString("\n") }
    }

    @Test
    fun `BR-27 저장에 실패하면 로그를 남기고 다음 실행 때 다시 저장한다`(output: CapturedOutput) {
        val id = scenario.addBooking("RM-102", "member1", "10:00~11:00", "PENDING")
        clock.stopAt("2027-01-05T10:00:00")

        scenario.inOtherTransaction { other ->
            // 이력을 저장하지 못하게 해서 잠금 대기 초과를 일으킨다.
            other.run("LOCK TABLE booking_history IN SHARE MODE")
            context.expirePending()
        }
        assertEquals("PENDING", scenario.booking(id)["status"])
        assertTrue("만료 정리를 멈추고 다음 실행 때 다시 한다" in output.all)

        context.expirePending()
        assertEquals("EXPIRED", scenario.booking(id)["status"])
    }
}

/** 등록된 만료 정리를 한 번 실행한다. */
fun ApplicationContext.expirePending() = getBeansOfType(ScheduledTaskHolder::class.java).values
    .flatMap { it.scheduledTasks }
    .forEach { it.task.runnable.run() }
