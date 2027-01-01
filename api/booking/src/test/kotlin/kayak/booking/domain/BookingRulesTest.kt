package kayak.booking.domain

import kayak.booking.domain.BookingFixture.BOOKER
import kayak.booking.domain.BookingFixture.NOW
import kayak.booking.domain.BookingFixture.OTHER_BOOKER
import kayak.booking.domain.BookingFixture.OTHER_PLACE
import kayak.booking.domain.BookingFixture.PLACE
import kayak.booking.domain.BookingFixture.RM_101
import kayak.booking.domain.BookingFixture.RM_102
import kayak.booking.domain.BookingFixture.RM_202
import kayak.booking.domain.BookingFixture.RM_301
import kayak.booking.domain.BookingFixture.assertRejected
import kayak.booking.domain.BookingFixture.at
import kayak.booking.domain.BookingFixture.create
import kayak.booking.domain.BookingFixture.period
import kayak.booking.domain.BookingFixture.stored
import kayak.common.DomainException
import kayak.place.domain.BookingTerms
import kayak.place.domain.OperatingHours
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** 신청할 수 있는 시간(BR-48). 신청의 규칙은 [BookingTest]가 확인한다. */
class BookingRulesTest {
    @Test
    fun `BR-48 타인의 예약과 겹치는 시간은 나오지 않는다`() {
        val starts = starts(minutes = 60, others = listOf(stored(period("10:00~11:00"), bookerId = OTHER_BOOKER)))

        assertEquals(between("08:00", "19:00") - setOf("09:30", "10:00", "10:30"), starts)
    }

    @Test
    fun `BR-20 BR-48 본인 예약과 이어져 최대 시간을 넘는 시간은 나오지 않는다`() {
        val own = listOf(stored(period("10:00~11:00")))

        assertEquals(between("08:00", "19:00") - setOf("09:30", "10:00", "10:30"), starts(minutes = 60, others = own))
        // 08:30과 11:00 시작은 합계가 150분이다.
        assertEquals(
            between("08:00", "18:30") - setOf("08:30", "09:00", "09:30", "10:00", "10:30", "11:00"),
            starts(minutes = 90, others = own),
        )
    }

    @Test
    fun `BR-21 BR-48 다른 장소의 본인 예약과 겹치는 시간도 나오지 않는다`() {
        val others = listOf(stored(period("10:00~11:00"), OTHER_PLACE), stored(period("14:00~15:00"), OTHER_PLACE, OTHER_BOOKER))

        assertEquals(between("08:00", "19:00") - setOf("09:30", "10:00", "10:30"), starts(minutes = 60, others = others))
    }

    @Test
    fun `BR-14 BR-48 즉시 이용할 수 있는 시간부터 나온다`() {
        val now = at("2027-01-04T09:10")

        assertEquals("09:00", starts(RM_101, "2027-01-04", 60, now).first())
        assertEquals("09:30", starts(RM_102, "2027-01-04", 60, now).first())
        assertEquals("09:30", starts(RM_101, "2027-01-04", 60, at("2027-01-04T09:30")).first())
    }

    @Test
    fun `BR-17 BR-48 24시간 장소는 시작 날짜만 맞으면 자정을 넘는 시간도 나온다`() {
        val periods = BookingRules(RM_301, NOW).findPeriodsStartingOn(LocalDate.parse("2027-01-05"), 60)

        assertEquals(48, periods.size)
        assertEquals(period("2027-01-05T00:00~2027-01-05T01:00"), periods.first())
        assertEquals(period("2027-01-05T23:30~2027-01-06T00:30"), periods.last())
    }

    @ParameterizedTest
    @CsvSource(
        "2027-01-05, 45, INVALID_BOOKING_TIME", "2027-01-05, 0, INVALID_BOOKING_TIME", "2027-01-05, -30, INVALID_BOOKING_TIME",
        "2027-01-05, 150, MAX_DURATION_EXCEEDED", "2027-01-05, 2147483640, MAX_DURATION_EXCEEDED",
        "2027-02-04, 60, BOOKING_WINDOW_EXCEEDED", "9999-12-31, 60, BOOKING_WINDOW_EXCEEDED",
        // 지난 날짜여도 이용 시간이 잘못되면 알린다.
        "2027-01-03, 45, INVALID_BOOKING_TIME", "2027-01-03, 150, MAX_DURATION_EXCEEDED",
        // 여러 개를 어기면 신청과 같은 순서로 알린다.
        "2027-02-04, 45, INVALID_BOOKING_TIME", "2027-02-04, 150, BOOKING_WINDOW_EXCEEDED",
    )
    fun `BR-11 BR-15 BR-18 BR-48 어느 시각이든 신청할 수 없으면 신청과 같은 이유로 거절한다`(
        date: LocalDate,
        minutes: Int,
        code: String,
    ) {
        assertRejected(BookingErrorCode.valueOf(code)) { BookingRules(RM_101, NOW).findPeriodsStartingOn(date, minutes) }
    }

    @Test
    fun `BR-37 BR-48 점검 중인 장소는 다른 조건보다 먼저 거절한다`() {
        assertRejected(BookingErrorCode.PLACE_IN_MAINTENANCE) {
            BookingRules(RM_101.copy(inMaintenance = true), NOW).findPeriodsStartingOn(LocalDate.parse("2027-02-04"), 45)
        }
    }

    /** 1908년 이전의 한국 자정은 30분 경계가 아니다. */
    @ParameterizedTest
    @CsvSource("2027-01-03", "1987-05-10", "1900-01-01", "0001-01-01")
    fun `BR-13 BR-48 지난 날짜는 빈 결과다`(date: LocalDate) {
        assertEquals(emptyList<BookingPeriod>(), BookingRules(RM_101, NOW).findPeriodsStartingOn(date, 60))
    }

    @Test
    fun `BR-16 BR-48 운영시간보다 긴 이용 시간은 빈 결과다`() {
        val terms = BookingTerms(6, OperatingHours(540, 600), 120, requiresApproval = false, inMaintenance = false)

        assertEquals(emptySet<String>(), starts(terms, minutes = 90))
    }

    @Test
    fun `BR-48 TC-41 나온 시간만 신청할 수 있다`() {
        val others = listOf(
            stored(period("2027-01-04T22:30~2027-01-05T00:00")),
            stored(period("09:00~10:00"), id = 2),
            stored(period("10:00~10:30"), id = 3, status = BookingStatus.PENDING),
            stored(period("12:00~13:00"), bookerId = OTHER_BOOKER, id = 4, status = BookingStatus.PENDING),
            stored(period("14:00~15:00"), bookerId = OTHER_BOOKER, id = 5, status = BookingStatus.CANCELLED),
            stored(period("16:00~17:00"), OTHER_PLACE, id = 6),
            stored(period("2027-01-06T00:00~2027-01-06T01:00"), id = 7),
        )
        var found = 0
        for (terms in listOf(RM_101, RM_102, RM_202, RM_301)) {
            for (now in listOf(NOW, at("2027-01-05T12:10"), at("2027-01-05T23:45"))) {
                for (minutes in listOf(30, 60, 120, 180, 240)) {
                    if (minutes > terms.maxMinutes) continue
                    val expected = between("00:00", "23:30").filter { canCreate(it, minutes, terms, now, others) }
                    val actual = starts(terms, minutes = minutes, now = now, others = others)
                    assertEquals(expected, actual.toList()) { "$terms, $now, ${minutes}분" }
                    found += actual.size
                }
            }
        }
        assertTrue(found > 100) { "$found" }
    }

    private fun canCreate(start: String, minutes: Int, terms: BookingTerms, now: Instant, others: List<Booking>): Boolean {
        val startAt = at("2027-01-05T$start")
        return try {
            create(BookingPeriod(startAt, startAt.plusSeconds(minutes * 60L)), terms, now = now, others = others)
            true
        } catch (_: DomainException) {
            false
        }
    }

    private fun starts(
        terms: BookingTerms = RM_101,
        date: String = "2027-01-05",
        minutes: Int,
        now: Instant = NOW,
        others: List<Booking> = emptyList(),
    ): Set<String> {
        val rules = BookingRules(terms, now)
        return rules.findPeriodsStartingOn(LocalDate.parse(date), minutes)
            .filter { rules.allowsAmong(others, it, PLACE, BOOKER) }
            .map { it.startAt.atZone(KOREA).toLocalTime().toString() }
            .toSet()
    }

    /** [first]부터 [last]까지 30분 간격의 시각. */
    private fun between(first: String, last: String): Set<String> =
        generateSequence(LocalTime.parse(first).toSecondOfDay()) { it + 1800 }
            .takeWhile { it <= LocalTime.parse(last).toSecondOfDay() }
            .map { LocalTime.ofSecondOfDay(it.toLong()).toString() }
            .toSet()
}
