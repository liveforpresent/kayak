package kayak.booking.domain

import kayak.booking.domain.BookingErrorCode.ATTENDEE_COUNT_OUT_OF_RANGE
import kayak.booking.domain.BookingErrorCode.BOOKER_TIME_OVERLAP
import kayak.booking.domain.BookingErrorCode.BOOKING_WINDOW_EXCEEDED
import kayak.booking.domain.BookingErrorCode.CONSECUTIVE_DURATION_EXCEEDED
import kayak.booking.domain.BookingErrorCode.MAX_DURATION_EXCEEDED
import kayak.booking.domain.BookingErrorCode.OUTSIDE_OPERATING_HOURS
import kayak.booking.domain.BookingErrorCode.PLACE_IN_MAINTENANCE
import kayak.booking.domain.BookingErrorCode.PLACE_TIME_OVERLAP
import kayak.booking.domain.BookingErrorCode.START_TIME_PASSED
import kayak.booking.domain.BookingFixture.OTHER_BOOKER
import kayak.booking.domain.BookingFixture.OTHER_PLACE
import kayak.booking.domain.BookingFixture.RM_101
import kayak.booking.domain.BookingFixture.RM_102
import kayak.booking.domain.BookingFixture.RM_202
import kayak.booking.domain.BookingFixture.RM_301
import kayak.booking.domain.BookingFixture.assertRejected
import kayak.booking.domain.BookingFixture.at
import kayak.booking.domain.BookingFixture.create
import kayak.booking.domain.BookingFixture.period
import kayak.booking.domain.BookingFixture.stored
import kayak.place.domain.BookingTerms
import kayak.place.domain.OperatingHours
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class BookingTest {
    @Test
    fun `BR-23 승인 필요 장소는 승인 대기, 나머지는 확정이 된다`() {
        assertEquals(BookingStatus.CONFIRMED, create(period("10:00~11:00"), RM_101).status)
        assertEquals(BookingStatus.PENDING, create(period("10:00~11:00"), RM_102).status)
    }

    @Test
    fun `BR-10 생성 시각에는 초 미만을 남긴다`() {
        val now = at("2027-01-04T09:00:00.900")
        assertEquals(now, create(period("10:00~11:00"), now = now).createdAt)
    }

    @Test
    fun `BR-37 점검 중인 장소는 모든 날짜의 신청을 거절한다`() {
        RM_202.requireNotInMaintenance()
        assertRejected(PLACE_IN_MAINTENANCE) { RM_202.copy(inMaintenance = true).requireNotInMaintenance() }
    }

    @ParameterizedTest
    @CsvSource("2027-01-05T09:59:59", "2027-01-05T09:59:59.999")
    fun `BR-13 승인 필요 장소는 시작 시각 전까지만 신청할 수 있다`(now: String) {
        create(period("10:00~11:00"), RM_102, now = at(now))
        assertRejected(START_TIME_PASSED) { create(period("10:00~11:00"), RM_102, now = at("2027-01-05T10:00:00")) }
        assertRejected(START_TIME_PASSED) { create(period("10:00~11:00"), RM_102, now = at("2027-01-05T10:05:00")) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["10:00:00", "10:05:00", "10:29:59", "10:29:59.999"])
    fun `BR-14 승인이 필요 없는 장소는 현재 구간부터 바로 이용한다`(time: String) {
        val now = at("2027-01-05T$time")
        val booking = create(period("10:00~11:00"), now = now)

        assertEquals(at("2027-01-05T10:00"), booking.period.startAt)
        assertEquals(now, booking.createdAt)
        assertEquals(BookingDisplayStatus.IN_USE, booking.displayStatus(now))
    }

    @Test
    fun `BR-13 BR-14 지난 구간은 신청할 수 없다`() {
        assertRejected(START_TIME_PASSED) { create(period("10:00~11:00"), now = at("2027-01-05T10:30")) }
        assertRejected(START_TIME_PASSED) { create(period("09:30~10:30"), now = at("2027-01-05T10:05")) }
    }

    @Test
    fun `BR-15 승인이 필요 없으면 30일 후, 필요하면 90일 후까지 신청한다`() {
        create(period("2027-02-03T10:00~2027-02-03T11:00"), RM_101)
        assertRejected(BOOKING_WINDOW_EXCEEDED) { create(period("2027-02-04T10:00~2027-02-04T11:00"), RM_101) }
        create(period("2027-04-04T10:00~2027-04-04T11:00"), RM_102)
        assertRejected(BOOKING_WINDOW_EXCEEDED) { create(period("2027-04-05T10:00~2027-04-05T11:00"), RM_102) }
        create(period("2027-02-03T23:00~2027-02-04T01:00"), RM_301)
    }

    @Test
    fun `BR-15 TC-08 예약 가능 기간은 한국 날짜로 계산한다`() {
        create(period("2027-02-04T10:00~2027-02-04T11:00"), now = at("2027-01-05T08:00"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["08:00~09:00", "19:00~20:00"])
    fun `BR-16 운영시간의 처음과 끝에 맞닿은 예약은 허용한다`(time: String) {
        create(period(time))
    }

    @ParameterizedTest
    @ValueSource(strings = ["07:30~08:30", "19:30~20:30", "20:00~21:00", "2027-01-05T19:30~2027-01-06T08:30"])
    fun `BR-16 운영시간을 벗어나면 거절한다`(time: String) {
        assertRejected(OUTSIDE_OPERATING_HOURS) { create(period(time)) }
    }

    @Test
    fun `BR-16 운영시간이 30분 배수가 아니어도 넘지 않는 예약만 허용한다`() {
        val terms = RM_101.copy(operatingHours = OperatingHours(495, 1245))
        create(period("08:30~09:00"), terms)
        create(period("20:00~20:30"), terms)
        assertRejected(OUTSIDE_OPERATING_HOURS) { create(period("08:00~09:00"), terms) }
        assertRejected(OUTSIDE_OPERATING_HOURS) { create(period("20:30~21:00"), terms) }
    }

    @Test
    fun `BR-17 24시간 장소만 자정을 넘길 수 있다`() {
        val overnight = period("2027-01-05T23:00~2027-01-06T01:00")
        create(overnight, RM_301)
        create(overnight, RM_301.copy(operatingHours = OperatingHours(0, 1440)))

        val untilMidnight = RM_301.copy(operatingHours = OperatingHours(540, 1440))
        assertRejected(OUTSIDE_OPERATING_HOURS) { create(overnight, untilMidnight) }
        create(period("2027-01-05T23:00~2027-01-06T00:00"), untilMidnight)
    }

    @Test
    fun `BR-17 TC-07 자정 직전에 닫는 장소는 자정을 넘길 수 없다`() {
        val terms = RM_101.copy(operatingHours = OperatingHours(0, 1410))
        assertRejected(OUTSIDE_OPERATING_HOURS) { create(period("2027-01-05T23:00~2027-01-06T00:30"), terms) }
    }

    @Test
    fun `BR-18 장소의 최대 시간까지만 허용한다`() {
        create(period("10:00~12:00"))
        assertRejected(MAX_DURATION_EXCEEDED) { create(period("10:00~12:30")) }

        val terms = RM_101.copy(maxBookingMinutes = 45)
        create(period("10:00~10:30"), terms)
        assertRejected(MAX_DURATION_EXCEEDED) { create(period("10:00~11:00"), terms) }
    }

    @Test
    fun `BR-19 최대 시간이 없으면 8시간까지 허용한다`() {
        create(period("09:00~17:00"), RM_202)
        assertRejected(MAX_DURATION_EXCEEDED) { create(period("09:00~17:30"), RM_202) }
        create(period("09:00~19:00"), RM_202.copy(maxBookingMinutes = 600))
    }

    @Test
    fun `BR-22 BR-02 인원은 1명부터 정원까지다`() {
        create(period("10:00~11:00"), attendeeCount = 1)
        create(period("10:00~11:00"), attendeeCount = 6)
        for (count in listOf(0, -1, 7)) {
            assertRejected(ATTENDEE_COUNT_OUT_OF_RANGE) { create(period("10:00~11:00"), attendeeCount = count) }
        }
    }

    @Test
    fun `BR-12 같은 장소의 승인 대기나 확정과 겹치면 거절한다`() {
        for (status in listOf(BookingStatus.PENDING, BookingStatus.CONFIRMED)) {
            val others = listOf(stored(period("10:00~11:00"), bookerId = OTHER_BOOKER, status = status))
            assertRejected(PLACE_TIME_OVERLAP) { create(period("10:30~11:30"), others = others) }
            create(period("11:00~12:00"), others = others)
        }
    }

    @Test
    fun `BR-12 거절, 취소, 만료된 예약의 시간은 비어 있다`() {
        for (status in listOf(BookingStatus.REJECTED, BookingStatus.CANCELLED, BookingStatus.EXPIRED)) {
            create(period("10:30~11:30"), others = listOf(stored(period("10:00~11:00"), status = status)))
        }
    }

    @Test
    fun `BR-12 TC-06 전날 시작한 예약과도 겹침을 비교한다`() {
        val overnight = stored(period("2027-01-05T23:00~2027-01-06T01:00"), bookerId = OTHER_BOOKER)
        assertRejected(PLACE_TIME_OVERLAP) {
            create(period("2027-01-06T00:30~2027-01-06T01:30"), RM_301, others = listOf(overnight))
        }
    }

    @Test
    fun `BR-21 같은 시간에 다른 장소를 예약할 수 없다`() {
        for (status in listOf(BookingStatus.PENDING, BookingStatus.CONFIRMED)) {
            val others = listOf(stored(period("10:00~11:00"), OTHER_PLACE, status = status))
            assertRejected(BOOKER_TIME_OVERLAP) { create(period("10:30~11:30"), others = others) }
            create(period("11:00~12:00"), others = others)
        }
    }

    @Test
    fun `BR-12 BR-21 같은 장소라도 본인 예약과 겹치면 본인 예약이 있다고 알린다`() {
        for (status in listOf(BookingStatus.PENDING, BookingStatus.CONFIRMED)) {
            val own = stored(period("10:00~11:00"), status = status)
            assertRejected(BOOKER_TIME_OVERLAP) { create(period("10:00~11:00"), others = listOf(own)) }
            val adjacent = stored(period("11:00~12:00"), bookerId = OTHER_BOOKER)
            assertRejected(BOOKER_TIME_OVERLAP) { create(period("10:30~11:30"), others = listOf(adjacent, own)) }
        }
    }

    @Test
    fun `BR-21 다른 사람이 다른 장소를 쓰는 것은 상관없다`() {
        create(period("10:00~11:00"), others = listOf(stored(period("10:00~11:00"), OTHER_PLACE, OTHER_BOOKER)))
    }

    @Test
    fun `BR-21 조기 반납한 예약은 줄어든 종료 시각까지만 비교한다`() {
        val returned = stored(period("10:00~10:30"), OTHER_PLACE, originalEndAt = at("2027-01-05T12:00"))
        val now = at("2027-01-05T10:05")
        assertRejected(BOOKER_TIME_OVERLAP) { create(period("10:00~11:00"), now = now, others = listOf(returned)) }
        create(period("10:30~11:30"), now = now, others = listOf(returned))
    }

    @Test
    fun `BR-20 앞뒤로 이어진 본인 예약을 합산한다`() {
        val before = stored(period("10:00~11:00"))
        val after = stored(period("12:00~13:00"))
        create(period("11:00~11:30"), others = listOf(before))
        create(period("11:00~12:00"), others = listOf(before))
        assertRejected(CONSECUTIVE_DURATION_EXCEEDED) { create(period("11:00~12:00"), others = listOf(after, before)) }
    }

    @Test
    fun `BR-20 TC-24 세 건 이상 이어져도 모두 합산한다`() {
        val chain = listOf("11:00~11:30", "10:00~10:30", "10:30~11:00").map { stored(period(it)) }
        assertRejected(CONSECUTIVE_DURATION_EXCEEDED) { create(period("11:30~12:30"), others = chain) }
        create(period("11:30~12:00"), others = chain)
    }

    @Test
    fun `BR-20 이미 끝난 예약도 맞닿아 있으면 줄어든 종료 시각으로 합산한다`() {
        val now = at("2027-01-05T11:05")
        val ended = listOf(stored(period("10:00~11:00")))
        assertRejected(CONSECUTIVE_DURATION_EXCEEDED) { create(period("11:00~12:30"), now = now, others = ended) }
        create(period("11:00~12:00"), now = now, others = ended)

        val returned = listOf(stored(period("10:00~10:30"), originalEndAt = at("2027-01-05T11:00")))
        create(period("11:00~13:00"), now = now, others = returned)
    }

    @Test
    fun `BR-20 BR-19 TC-06 자정에서 이어진 예약도 합산한다`() {
        val terms = RM_301.copy(maxBookingMinutes = null)
        val evening = stored(period("2027-01-05T18:00~2027-01-06T00:00"))
        assertRejected(CONSECUTIVE_DURATION_EXCEEDED) {
            create(period("2027-01-06T00:00~2027-01-06T03:00"), terms, others = listOf(evening))
        }
    }

    @Test
    fun `BR-20 떨어져 있거나 남의 예약이거나 다른 장소이거나 취소했으면 합산하지 않는다`() {
        val others = listOf(
            stored(period("08:30~09:30")),
            stored(period("09:00~10:00"), bookerId = OTHER_BOOKER),
            stored(period("09:00~10:00"), OTHER_PLACE),
            stored(period("09:00~10:00"), status = BookingStatus.CANCELLED),
        )
        create(period("10:00~12:00"), others = others)
    }

    @Test
    fun `BR-27 시작 시각이 지난 승인 대기는 겹침, 동시 예약, 합산에서 제외한다`() {
        val now = at("2027-01-05T10:05")
        val pending = BookingStatus.PENDING
        create(period("10:30~11:30"), now = now, others = listOf(stored(period("10:00~11:00"), status = pending)))
        create(period("10:30~11:30"), now = now, others = listOf(stored(period("10:00~11:00"), OTHER_PLACE, status = pending)))
        create(period("10:30~12:30"), now = now, others = listOf(stored(period("10:00~10:30"), status = pending)))
    }

    @Test
    fun `BR-27 BR-40 시작 시각이 되면 만료하고 이력의 시각은 시작 시각이다`() {
        val booking = stored(period("10:00~11:00"), status = BookingStatus.PENDING)
        assertEquals(null, booking.expireIfStarted(at("2027-01-05T09:59:59.999")))
        assertEquals(BookingStatus.PENDING, booking.status)

        val history = booking.expireIfStarted(at("2027-01-05T10:00:00"))
        assertEquals(BookingStatus.EXPIRED, booking.status)
        val expected = BookingHistory(
            booking.id, null, BookingAction.EXPIRE, null,
            mapOf("status" to "PENDING"), mapOf("status" to "EXPIRED"), at("2027-01-05T10:00"),
        )
        assertEquals(expected, history)
    }

    @Test
    fun `BR-27 확정 예약은 만료하지 않는다`() {
        val booking = stored(period("10:00~11:00"))
        assertEquals(null, booking.expireIfStarted(at("2027-01-05T10:00")))
        assertEquals(BookingStatus.CONFIRMED, booking.status)
    }

    @ParameterizedTest
    @CsvSource(
        "CONFIRMED, 09:59:59, CONFIRMED", "CONFIRMED, 10:00:00, IN_USE", "CONFIRMED, 10:59:59.999, IN_USE",
        "CONFIRMED, 11:00:00, ENDED", "PENDING, 09:59:59, PENDING", "PENDING, 10:00:00, EXPIRED",
        "CANCELLED, 10:30:00, CANCELLED", "REJECTED, 10:30:00, REJECTED", "EXPIRED, 11:30:00, EXPIRED",
    )
    internal fun `BR-39 이용 중과 종료와 만료는 현재 시각으로 판단한다`(
        status: BookingStatus,
        time: String,
        expected: BookingDisplayStatus,
    ) {
        assertEquals(expected, stored(period("10:00~11:00"), status = status).displayStatus(at("2027-01-05T$time")))
    }

    @Test
    fun `BR-11~BR-22 여러 규칙을 어기면 정한 순서에서 앞선 이유를 알린다`() {
        val now = at("2027-01-05T10:05")
        val strict = BookingTerms(1, OperatingHours(540, 600), 30, requiresApproval = false, inMaintenance = false)
        val others = listOf(stored(period("08:00~13:00"), bookerId = OTHER_BOOKER), stored(period("08:00~13:00"), OTHER_PLACE))
        fun rejected(code: BookingErrorCode, time: String, terms: BookingTerms, count: Int = 9) =
            assertRejected(code) { create(period(time), terms, count, now, others) }

        rejected(START_TIME_PASSED, "08:00~09:00", strict)
        rejected(BOOKING_WINDOW_EXCEEDED, "2027-03-05T20:00~2027-03-05T21:00", strict)
        rejected(OUTSIDE_OPERATING_HOURS, "10:30~11:30", strict)
        rejected(MAX_DURATION_EXCEEDED, "10:30~11:30", strict.copy(operatingHours = null))
        rejected(ATTENDEE_COUNT_OUT_OF_RANGE, "10:30~11:00", strict.copy(operatingHours = null))
        rejected(BOOKER_TIME_OVERLAP, "10:30~11:00", strict.copy(operatingHours = null), 1)
        assertRejected(PLACE_TIME_OVERLAP) {
            val ownAdjacent = stored(period("10:00~10:30"))
            create(period("10:30~11:00"), strict.copy(operatingHours = null), 1, now, listOf(ownAdjacent, others[0]))
        }
    }
}
