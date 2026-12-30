package kayak.bootstrap.booking

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import kayak.bootstrap.ApiClient
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.SqlRecorder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate

/**
 * 장소와 시간으로 찾는 조회가 겹침 제약의 인덱스에서 시간까지 찾는지 확인한다.
 * 시간을 인덱스 밖에서 걸러도 결과는 같으므로 다른 테스트로는 느려진 것을 알 수 없다.
 */
@IntegrationTest
class BookingQueryPlanTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val hibernateSql: SqlRecorder,
) {
    private val admin = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        scenario.addPlace("T-1")
        admin.login("admin1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `INF-07 신청은 장소와 예약자의 주변 예약을 시간으로 찾는다`() {
        val statements = hibernateSql.record { assertEquals(201, admin.book("T-1", "10:00~11:00").status) }

        val plan = explain(statements.single { it.trimStart().startsWith("select", ignoreCase = true) && "'CONFIRMED'" in it })
        assertSearchesByTime(plan, "ex_booking_place")
        assertSearchesByTime(plan, "ex_booking_booker")
    }

    @Test
    fun `INF-07 장소 일정은 시간대를 차지하는 예약을 시간으로 찾는다`() {
        val statements = jdbcSql { assertEquals(200, admin.get("/api/places/T-1/schedule").status) }

        assertSearchesByTime(explain(statements.single { "FROM booking b" in it }), "ex_booking_place")
    }

    @Test
    fun `INF-07 점검 영향 예약은 목록과 전체 건수를 모두 시간으로 찾는다`() {
        val statements = jdbcSql { assertEquals(200, admin.get("/api/admin/places/T-1/affected-bookings").status) }

        val queries = statements.filter { "FROM booking b" in it }
        assertEquals(2, queries.size) { statements.joinToString("\n") }
        queries.forEach { assertSearchesByTime(explain(it), "ex_booking_place") }
    }

    /** 인덱스에서 찾는 조건에 범위 비교(`&&`)가 없으면 그 장소나 예약자의 지난 예약까지 모두 읽는다. */
    private fun assertSearchesByTime(plan: String, index: String) =
        assertTrue(Regex("$index\\b.*\\n\\s*Index Cond: .*&&").containsMatchIn(plan)) { plan }

    /** 지난 예약이 쌓였을 때의 실행 계획. 매개변수의 값에 따라 달라지지 않도록 generic plan을 본다. */
    private fun explain(sql: String): String {
        var number = 0
        val numbered = Regex("\\?").replace(sql) { "\$${++number}" }
        val values = List(number) { "NULL" }.joinToString()
        val plan = mutableListOf<String>()
        scenario.inOtherTransaction { connection ->
            connection.run(PAST_BOOKINGS)
            connection.run("ANALYZE booking")
            connection.run("SET LOCAL plan_cache_mode = force_generic_plan")
            connection.run("PREPARE recorded AS $numbered")
            connection.createStatement().use { statement ->
                statement.executeQuery("EXPLAIN (COSTS OFF) EXECUTE recorded($values)").use { rows ->
                    while (rows.next()) plan += rows.getString(1)
                }
            }
            connection.run("DEALLOCATE recorded")
        }
        return plan.joinToString("\n")
    }

    /** `JdbcClient`가 실행한 SQL. Hibernate를 거치지 않아 [SqlRecorder]에 남지 않으므로 Spring의 로그에서 읽는다. */
    private fun jdbcSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger(JdbcTemplate::class.java) as Logger
        val previousLevel = logger.level
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.level = Level.DEBUG
        logger.addAppender(appender)
        try {
            action()
        } finally {
            logger.detachAppender(appender)
            logger.level = previousLevel
        }
        return appender.list.toList().map { it.formattedMessage }
            .filter { it.startsWith("Executing prepared SQL statement [") }
            .map { it.substringAfter("[").substringBeforeLast("]") }
    }

    private companion object {
        /** 모든 장소와 계정에 고르게 나눈 1시간짜리 지난 예약 5,000건. */
        const val PAST_BOOKINGS = """
            INSERT INTO booking (id, place_id, booker_id, start_at, end_at, original_end_at, title, purpose,
                                 attendee_count, status, created_at, version)
            SELECT uuidv7(), p.id, m.id, t.at, t.at + interval '1 hour', t.at + interval '1 hour', '제목', '목적',
                   1, 'CONFIRMED', t.at, 0
            FROM generate_series(0, 4999) AS n
            CROSS JOIN LATERAL (SELECT timestamptz '2026-01-01T00:00:00Z' + n * interval '1 hour' AS at) AS t
            JOIN (SELECT id, row_number() OVER (ORDER BY id) - 1 AS i, count(*) OVER () AS size FROM place) AS p
                ON p.i = n % p.size
            JOIN (SELECT id, row_number() OVER (ORDER BY id) - 1 AS i, count(*) OVER () AS size FROM member) AS m
                ON m.i = n % m.size
        """
    }
}
