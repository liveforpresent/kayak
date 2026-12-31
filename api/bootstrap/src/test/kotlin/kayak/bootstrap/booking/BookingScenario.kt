package kayak.bootstrap.booking

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.TestClock
import kayak.common.generateUuid
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.jdbc.core.simple.JdbcClient
import java.sql.Connection
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import javax.sql.DataSource

/** 예약 테스트의 준비와 정리. 시각은 한국 시간이고, 날짜를 생략하면 2027-01-05다. */
class BookingScenario(private val jdbc: JdbcClient, private val dataSource: DataSource, private val clock: TestClock) {
    fun start() = clock.stopAt("2027-01-04T09:00:00")

    /** 다른 테스트가 장소와 계정을 지울 수 있도록 예약을 남기지 않는다. */
    fun clean() {
        clock.reset()
        jdbc.sql("DELETE FROM booking_history").update()
        jdbc.sql("DELETE FROM booking").update()
        jdbc.sql("DELETE FROM place_history").update()
        jdbc.sql("DELETE FROM place WHERE id LIKE 'T-%'").update()
        jdbc.sql("UPDATE place SET requires_approval = false WHERE id = 'RM-101'").update()
    }

    /** 24시간 여는 장소를 추가한다. */
    fun addPlace(id: String, maxBookingMinutes: Int? = null) {
        jdbc.sql(
            """
            INSERT INTO place (id, name, building, floor, capacity, amenities, max_booking_minutes, requires_approval, status, version)
            VALUES (:id, :id, '본관', 1, 10, '{}', CAST(:max AS int), false, 'ACTIVE', 0)
            """,
        ).param("id", id).param("max", maxBookingMinutes).update()
    }

    /** 규칙을 거치지 않고 예약을 저장한다. [time]은 `10:00~11:00`이나 날짜를 붙인 형식이다. */
    fun addBooking(placeId: String, loginId: String, time: String, status: String = "CONFIRMED"): UUID =
        dataSource.connection.use { it.insertBooking(placeId, loginId, time, status) }

    fun bookings(): List<Map<String, Any?>> = jdbc.sql("SELECT * FROM booking ORDER BY id").query().listOfRows()

    fun booking(id: UUID): Map<String, Any?> = bookings().single { it["id"] == id }

    /** 다른 트랜잭션 하나를 열어 [action]을 실행한다. 커밋하지 않으면 되돌린다. */
    fun inOtherTransaction(action: (Connection) -> Unit) {
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                action(connection)
            } finally {
                connection.rollback()
                connection.autoCommit = true
            }
        }
    }

    /** DB 연결 [count]개가 잠금을 기다릴 때까지 확인한다. */
    fun awaitLockWaits(count: Int = 1) {
        val deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos()
        while (lockWaits() < count) {
            check(System.nanoTime() < deadline) { "잠금을 기다리는 연결이 ${count}개가 되지 않았다" }
            Thread.sleep(10)
        }
    }

    /** 잠금을 기다리는 쿼리를 취소한다. 쿼리 시간 제한을 넘겼을 때와 같은 오류(`57014`)가 난다. */
    fun cancelLockWaits() {
        jdbc.sql(
            """
            SELECT pg_cancel_backend(pid) FROM pg_stat_activity
            WHERE datname = current_database() AND wait_event_type = 'Lock'
            """,
        ).query().listOfRows()
    }

    /** 잠금을 기다리는 DB 연결의 수 */
    fun lockWaits(): Int = jdbc.sql(
        "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'",
    ).query(Int::class.java).single()
}

fun Connection.insertBooking(placeId: String, loginId: String, time: String, status: String = "CONFIRMED"): UUID {
    val (startAt, endAt) = time.split("~").map { instant(it) }
    val sql = """
        INSERT INTO booking (id, place_id, booker_id, start_at, end_at, original_end_at, title, purpose,
                             attendee_count, status, created_at, version)
        SELECT '${generateUuid()}', '$placeId', id, '$startAt', '$endAt', '$endAt', '비밀 제목', '비밀 목적',
               3, '$status', '2027-01-04T00:00:00Z', 0
        FROM member WHERE login_id = '$loginId'
        RETURNING id
    """
    return createStatement().use { statement ->
        statement.executeQuery(sql).use { rows ->
            check(rows.next()) { "없는 계정: $loginId" }
            rows.getObject(1, UUID::class.java)
        }
    }
}

fun Connection.run(sql: String) {
    createStatement().use { it.execute(sql) }
}

fun instant(korean: String): Instant {
    val time = if ('T' in korean) korean else "2027-01-05T$korean"
    return Instant.parse("$time:00+09:00")
}

/** [changes]의 값이 null이면 항목을 뺀다. 값은 JSON 그대로 쓴다. */
fun bookingJson(placeId: String, time: String, vararg changes: Pair<String, String?>): String {
    val (startAt, endAt) = time.split("~").map { "\"${if ('T' in it) it else "2027-01-05T$it"}:00+09:00\"" }
    val fields = linkedMapOf<String, String?>(
        "placeId" to "\"$placeId\"", "startAt" to startAt, "endAt" to endAt,
        "title" to "\"주간 회의\"", "purpose" to "\"진행 상황 공유\"", "attendeeCount" to "2",
    ) + changes
    return fields.filterValues { it != null }.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
}

fun ApiClient.book(placeId: String, time: String, vararg changes: Pair<String, String?>): ApiResponse =
    postJson("/api/bookings", bookingJson(placeId, time, *changes))

/** 요청들을 동시에 보내고 응답을 순서대로 돌려준다. */
fun sendTogether(requests: List<() -> ApiResponse>): List<ApiResponse> =
    Executors.newVirtualThreadPerTaskExecutor().use { executor ->
        requests.map { CompletableFuture.supplyAsync(it, executor) }.map { it.join() }
    }

@TestConfiguration(proxyBeanMethods = false)
class BookingScenarioConfiguration {
    @Bean
    fun bookingScenario(jdbc: JdbcClient, dataSource: DataSource, clock: TestClock) =
        BookingScenario(jdbc, dataSource, clock)
}
