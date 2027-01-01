package kayak.bootstrap.booking

import com.jayway.jsonpath.JsonPath
import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiResponse
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.SqlRecorder
import kayak.bootstrap.TestClock
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID

@IntegrationTest
class SearchAvailableTimesTest(
    @LocalServerPort private val port: Int,
    private val scenario: BookingScenario,
    private val clock: TestClock,
    private val jdbc: JdbcClient,
    private val sql: SqlRecorder,
) {
    private val member1 = ApiClient(port)

    @BeforeEach
    fun prepare() {
        scenario.start()
        member1.login("member1")
    }

    @AfterEach
    fun clean() = scenario.clean()

    @Test
    fun `BR-14 BR-48 판단한 시각과 신청할 수 있는 시간을 빠른 순으로 보여준다`() {
        clock.stopAt("2027-01-05T18:10:20.900")
        scenario.addBooking("RM-101", "member2", "19:00~19:30")

        val response = search("RM-101", "2027-01-05", 30)

        assertEquals(200, response.status) { response.body }
        fun time(start: String, end: String) =
            mapOf("startAt" to "2027-01-05T$start:00+09:00", "endAt" to "2027-01-05T$end:00+09:00")
        val expected = mapOf(
            "checkedAt" to "2027-01-05T18:10:20+09:00",
            "times" to listOf(time("18:00", "18:30"), time("18:30", "19:00"), time("19:30", "20:00")),
        )
        assertEquals(expected, response.json)
    }

    @Test
    fun `BR-10~BR-21 BR-27 BR-37 BR-48 TC-41 조회에 나온 시간만 실제로 신청할 수 있다`() {
        clock.stopAt("2027-01-05T10:05:00")
        scenario.addBooking("RM-101", "member1", "09:00~10:00")
        scenario.addBooking("RM-101", "member2", "12:00~13:00", "PENDING")
        scenario.addBooking("RM-101", "member2", "14:00~15:00", "CANCELLED")
        scenario.addBooking("RM-102", "member2", "10:00~12:00", "PENDING") // 저장되지 않은 만료
        scenario.addBooking("RM-102", "member1", "13:00~14:00", "PENDING")
        scenario.addBooking("RM-301", "member1", "22:30~2027-01-06T00:00")
        scenario.addBooking("RM-301", "member2", "2027-01-06T04:00~2027-01-06T05:00")
        scenario.addBooking("RM-201", "member1", "2027-01-06T09:30~2027-01-06T10:00")
        scenario.addBooking("RM-201", "member1", "10:00~11:00", "PENDING") // 저장되지 않은 본인의 만료

        for (placeId in listOf("RM-101", "RM-102", "RM-301")) {
            for (date in listOf("2027-01-05", "2027-01-06")) {
                for (minutes in listOf(60, 120)) assertSameAsBooking(placeId, date, minutes)
            }
        }
    }

    @Test
    fun `BR-12 BR-17 BR-20 BR-48 TC-44 앞뒤 날짜의 예약도 신청과 같이 판단한다`() {
        listOf("T-BEFORE", "T-AFTER", "T-ACROSS").forEach { scenario.addPlace(it, maxBookingMinutes = 480) }
        scenario.addBooking("T-BEFORE", "member1", "2027-01-07T18:00~2027-01-07T22:00")
        scenario.addBooking("T-BEFORE", "member1", "2027-01-07T22:00~2027-01-08T00:00")
        scenario.addBooking("T-AFTER", "member1", "2027-01-10T00:00~2027-01-10T02:00")
        scenario.addBooking("T-AFTER", "member1", "2027-01-10T02:00~2027-01-10T06:00")
        scenario.addBooking("T-ACROSS", "member2", "2027-01-11T23:00~2027-01-12T01:00")
        scenario.addBooking("T-ACROSS", "member2", "2027-01-13T00:00~2027-01-13T01:00")

        val before = assertSameAsBooking("T-BEFORE", "2027-01-08", 150)
        val after = assertSameAsBooking("T-AFTER", "2027-01-09", 150)
        val across = assertSameAsBooking("T-ACROSS", "2027-01-12", 60)

        // 직접 맞닿은 예약 너머까지 더하면 510분이다.
        assertEquals("2027-01-08T00:30:00+09:00", before.first())
        assertEquals("2027-01-09T21:00:00+09:00", after.last())
        assertEquals(listOf("2027-01-12T01:00:00+09:00", "2027-01-12T23:00:00+09:00"), listOf(across.first(), across.last()))
    }

    @Test
    fun `BR-16 BR-48 TC-45 30분 경계가 아니거나 자정에 끝나는 운영시간도 신청과 같이 판단한다`() {
        val expected = mapOf((495 to 1185) to ("08:30" to "18:30"), (540 to 1440) to ("09:00" to "23:00"), (0 to 1410) to ("00:00" to "22:30"))
        scenario.addPlace("T-HOURS")
        for ((hours, range) in expected) {
            jdbc.sql("UPDATE place SET open_minute = :open, close_minute = :close WHERE id = 'T-HOURS'")
                .param("open", hours.first).param("close", hours.second).update()

            val found = assertSameAsBooking("T-HOURS", "2027-01-06", 60)

            assertEquals("2027-01-06T${range.first}:00+09:00", found.first())
            assertEquals("2027-01-06T${range.second}:00+09:00", found.last())
        }
    }

    @Test
    fun `BR-20 BR-35 BR-48 TC-46 일찍 끝난 예약은 실제 종료 시각으로 판단한다`() {
        clock.stopAt("2027-01-05T10:45:00")
        val id = scenario.addBooking("RM-101", "member1", "10:00~11:00")
        jdbc.sql("UPDATE booking SET original_end_at = :end WHERE id = :id")
            .param("end", instant("12:00").atOffset(ZoneOffset.UTC)).param("id", id).update()
        val member2 = ApiClient(port).apply { login("member2") }

        assertEquals("2027-01-05T11:30:00+09:00", assertSameAsBooking("RM-101", "2027-01-05", 90).first())
        assertEquals("2027-01-05T11:00:00+09:00", assertSameAsBooking("RM-101", "2027-01-05", 60).first())
        assertEquals("2027-01-05T11:00:00+09:00", startsOf(search("RM-101", "2027-01-05", 90, member2)).first())
    }

    @Test
    fun `BR-48 시작 시각이 많아도 조회는 두 번이고 잠그지 않는다`() {
        scenario.addBooking("RM-301", "member2", "10:00~11:00")
        lateinit var response: ApiResponse

        val statements = sql.record { response = search("RM-301", "2027-01-05", 30) }

        assertEquals(46, startsOf(response).size)
        assertEquals(2, statements.size) { "$statements" }
        assertTrue(statements.none { Regex("for (no key )?(update|share)", RegexOption.IGNORE_CASE) in it }) { "$statements" }
    }

    @Test
    fun `BR-41 BR-48 TC-42 예약자와 장소가 잠겨 있어도 기다리지 않는다`() {
        scenario.inOtherTransaction { other ->
            other.run("SELECT 1 FROM member WHERE login_id = 'member1' FOR UPDATE")
            other.run("SELECT 1 FROM place WHERE id = 'RM-101' FOR UPDATE")
            other.insertBooking("RM-101", "member2", "10:00~11:00")

            val response = search("RM-101", "2027-01-05", 60)

            assertEquals(200, response.status) { response.body }
            // 커밋하지 않은 예약은 보이지 않는다.
            assertEquals(23, startsOf(response).size)
        }
    }

    @Test
    fun `BR-04 BR-48 TC-43 타인의 예약이 승인 대기인지는 드러나지 않는다`() {
        val id = scenario.addBooking("RM-102", "member2", "10:00~11:00", "PENDING")
        val pending = search("RM-102", "2027-01-05", 60)
        jdbc.sql("UPDATE booking SET status = 'CONFIRMED' WHERE id = :id").param("id", id).update()
        val confirmed = search("RM-102", "2027-01-05", 60)

        assertEquals(200, pending.status) { pending.body }
        assertEquals(listOf("2027-01-05T09:00:00+09:00", "2027-01-05T11:00:00+09:00"), startsOf(pending).take(2))
        assertEquals(pending.body, confirmed.body)
    }

    @Test
    fun `BR-02 BR-48 관리자도 본인이 신청할 수 있는 시간을 본다`() {
        val admin = ApiClient(port).apply { login("admin1") }
        scenario.addBooking("RM-301", "member1", "10:00~11:00")
        scenario.addBooking("RM-301", "admin1", "14:00~15:00")

        val starts = startsOf(search("RM-101", "2027-01-05", 60, admin))

        assertTrue("2027-01-05T10:00:00+09:00" in starts) { "$starts" }
        assertTrue("2027-01-05T14:00:00+09:00" !in starts) { "$starts" }
    }

    @ParameterizedTest
    @CsvSource(
        "RM-202, 2027-01-05, 60, 422, PLACE_IN_MAINTENANCE", "RM-101, 2027-01-05, 45, 422, INVALID_BOOKING_TIME",
        "RM-101, 2027-01-05, 0, 422, INVALID_BOOKING_TIME", "RM-101, 2027-01-05, 150, 422, MAX_DURATION_EXCEEDED",
        "RM-101, 2027-02-04, 60, 422, BOOKING_WINDOW_EXCEEDED", "RM-999, 2027-01-05, 45, 404, PLACE_NOT_FOUND",
    )
    fun `BR-48 신청할 수 없는 조건은 신청과 같은 이유로 거절한다`(
        placeId: String,
        date: String,
        minutes: Int,
        status: Int,
        code: String,
    ) {
        val response = search(placeId, date, minutes)

        assertEquals(status, response.status) { response.body }
        assertEquals(code, response.code)
        if (minutes > 0) {
            val end = LocalDateTime.parse("${date}T10:00").plusMinutes(minutes.toLong())
            val booked = member1.book(placeId, "${date}T10:00~$end")
            assertEquals(response.json["detail"], booked.json["detail"])
        }
    }

    @ParameterizedTest
    @CsvSource("2027-01-03", "1900-01-01", "0001-01-01")
    fun `BR-13 BR-48 지난 날짜는 빈 목록이다`(date: String) {
        val response = search("RM-101", date, 60)

        assertEquals(200, response.status) { response.body }
        assertEquals(emptyList<String>(), startsOf(response))
    }

    @ParameterizedTest
    @CsvSource(
        "''", "date=2027-01-05", "durationMinutes=60", "date=&durationMinutes=60", "date=2027-01-05&durationMinutes=",
        "date=2027-1-5&durationMinutes=60", "date=2027-02-30&durationMinutes=60", "date=%2B10000-01-05&durationMinutes=60",
        "date=2027-01-05&durationMinutes=1.5", "date=2027-01-05&durationMinutes=hour", "date=2027-01-05&durationMinutes=9999999999",
    )
    fun `BR-48 형식이 틀린 조건은 400이다`(query: String) {
        val response = member1.get("/api/places/RM-101/available-times?$query")

        assertEquals(400, response.status) { response.body }
        assertEquals("INVALID_REQUEST", response.code)
    }

    @Test
    fun `BR-01 BR-48 로그인하지 않으면 조회할 수 없다`() {
        assertEquals(401, search("RM-101", "2027-01-05", 60, ApiClient(port)).status)
    }

    /** 그날의 모든 30분 경계에 실제로 신청해 본 결과와 비교하고, 조회에 나온 시작 시각을 돌려준다. */
    private fun assertSameAsBooking(placeId: String, date: String, minutes: Int): List<String> {
        val response = search(placeId, date, minutes)
        assertEquals(200, response.status) { response.body }
        val found = startsOf(response)

        val starts = List(48) { LocalDateTime.parse("${date}T00:00").plusMinutes(it * 30L) }
        val booked = starts.filter { canBook(placeId, it, minutes) }.map { "$it:00+09:00" }
        assertEquals(booked, found) { "$placeId, $date, ${minutes}분" }
        assertTrue(found.size in 1..47) { "$placeId, $date, ${minutes}분: $found" }
        return found
    }

    /** 신청해 보고 처음 상태로 되돌린다. */
    private fun canBook(placeId: String, start: LocalDateTime, minutes: Int): Boolean {
        val response = member1.book(placeId, "$start~${start.plusMinutes(minutes.toLong())}")
        assertTrue(response.status in setOf(201, 409, 422)) { response.body }
        if (response.status != 201) return false
        jdbc.sql("DELETE FROM booking_history").update()
        jdbc.sql("DELETE FROM booking WHERE id = :id").param("id", UUID.fromString(response.json["id"] as String)).update()
        jdbc.sql("UPDATE booking SET status = 'PENDING' WHERE status = 'EXPIRED'").update()
        return true
    }

    private fun search(placeId: String, date: String, minutes: Int, client: ApiClient = member1): ApiResponse =
        client.get("/api/places/$placeId/available-times?date=$date&durationMinutes=$minutes")

    private fun startsOf(response: ApiResponse): List<String> = JsonPath.read(response.body, "$.times[*].startAt")
}
