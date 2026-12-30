package kayak.booking.domain

import kayak.booking.domain.BookingErrorCode.END_TIME_UNCHANGED
import kayak.booking.domain.BookingErrorCode.INVALID_BOOKING_STATUS
import kayak.booking.domain.BookingErrorCode.NOT_BOOKER
import kayak.booking.domain.BookingErrorCode.OWN_BOOKING_NOT_ALLOWED
import kayak.booking.domain.BookingFixture.BOOKER
import kayak.booking.domain.BookingFixture.OTHER_BOOKER
import kayak.booking.domain.BookingFixture.assertRejected
import kayak.booking.domain.BookingFixture.at
import kayak.booking.domain.BookingFixture.period
import kayak.booking.domain.BookingFixture.stored
import kayak.member.domain.Actor
import kayak.member.domain.Role
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource

class BookingEndingTest {
    private val booker = Actor(BOOKER, Role.MEMBER)
    private val admin = Actor(OTHER_BOOKER, Role.ADMIN)
    private val reason = ProcessingReason.of("긴급 점검")
    private val beforeStart = at("2027-01-05T09:59:59.999")
    private val onStart = at("2027-01-05T10:00:00")

    private fun booking(status: BookingStatus = BookingStatus.CONFIRMED, time: String = "10:00~12:00") =
        stored(period(time), status = status)

    @ParameterizedTest
    @EnumSource(names = ["PENDING", "CONFIRMED"])
    internal fun `BR-34 BR-40 예약자는 시작 전의 승인 대기와 확정을 취소한다`(status: BookingStatus) {
        val booking = booking(status)

        val history = booking.cancel(booker, beforeStart)

        assertEquals(BookingStatus.CANCELLED, booking.status)
        val expected = BookingHistory(
            booking.id, BOOKER, BookingAction.CANCEL, null,
            mapOf("status" to status.name), mapOf("status" to "CANCELLED"), beforeStart,
        )
        assertEquals(expected, history)
    }

    @Test
    fun `BR-36 BR-40 관리자는 시작 전의 확정을 사유를 남기고 취소한다`() {
        val booking = booking()

        val history = booking.cancelByAdmin(admin, reason, beforeStart)

        assertEquals(BookingStatus.CANCELLED, booking.status)
        val expected = BookingHistory(
            booking.id, OTHER_BOOKER, BookingAction.CANCEL, "긴급 점검",
            mapOf("status" to "CONFIRMED"), mapOf("status" to "CANCELLED"), beforeStart,
        )
        assertEquals(expected, history)
    }

    @Test
    fun `BR-36 관리자는 승인 대기를 취소할 수 없다`() {
        assertRejected(INVALID_BOOKING_STATUS) { booking(BookingStatus.PENDING).cancelByAdmin(admin, reason, beforeStart) }
    }

    @Test
    fun `BR-10 BR-34 BR-35 BR-36 시작 시각 정각부터 취소는 할 수 없고 조기 반납과 조기 종료만 할 수 있다`() {
        assertRejected(INVALID_BOOKING_STATUS) { booking().cancel(booker, onStart) }
        assertRejected(INVALID_BOOKING_STATUS) { booking(BookingStatus.PENDING).cancel(booker, onStart) }
        assertRejected(INVALID_BOOKING_STATUS) { booking().cancelByAdmin(admin, reason, onStart) }
        assertRejected(INVALID_BOOKING_STATUS) { booking().returnEarly(booker, beforeStart) }
        assertRejected(INVALID_BOOKING_STATUS) { booking().endEarly(admin, reason, beforeStart) }
        booking().returnEarly(booker, onStart)
        booking().endEarly(admin, reason, onStart)
    }

    @ParameterizedTest
    @CsvSource(
        "10:00:00, 10:30", "10:20:00, 10:30", "10:30:00, 10:30", "10:30:01, 11:00", "10:40:00, 11:00",
        "11:00:00, 11:00", "11:00:00.400, 11:00", "11:29:59, 11:30", "11:30:00.999, 11:30",
    )
    fun `BR-10 BR-35 BR-36 BR-40 종료 시각을 가까운 30분 경계로 줄이고 원래 종료 시각을 이력에 남긴다`(time: String, endTime: String) {
        val now = at("2027-01-05T$time")
        val endAt = at("2027-01-05T$endTime")
        val returned = booking()
        val ended = booking()

        val histories = listOf(returned.returnEarly(booker, now), ended.endEarly(admin, reason, now))

        for (booking in listOf(returned, ended)) {
            assertEquals(period("10:00~$endTime"), booking.period)
            assertEquals(at("2027-01-05T12:00"), booking.originalEndAt)
            assertEquals(BookingStatus.CONFIRMED, booking.status)
        }
        val before = mapOf("endAt" to "2027-01-05T03:00:00Z")
        val after = mapOf("endAt" to endAt.toString())
        val expected = listOf(
            BookingHistory(returned.id, BOOKER, BookingAction.RETURN_EARLY, null, before, after, now),
            BookingHistory(ended.id, OTHER_BOOKER, BookingAction.END_EARLY, "긴급 점검", before, after, now),
        )
        assertEquals(expected, histories)
    }

    @ParameterizedTest
    @CsvSource("10:00~12:00, 11:30:01", "10:00~12:00, 11:59:59", "10:00~10:30, 10:00:00", "10:00~10:30, 10:29:59")
    fun `BR-35 BR-36 종료 시각이 달라지지 않으면 거절한다`(time: String, now: String) {
        val booking = booking(time = time)

        assertRejected(END_TIME_UNCHANGED) { booking.returnEarly(booker, at("2027-01-05T$now")) }
        assertRejected(END_TIME_UNCHANGED) { booking.endEarly(admin, reason, at("2027-01-05T$now")) }
        assertEquals(period(time), booking.period)
    }

    @Test
    fun `BR-35 TC-07 자정을 넘는 예약은 24시에 끝날 수 있다`() {
        val booking = stored(period("2027-01-05T23:00~2027-01-06T01:00"))

        booking.returnEarly(booker, at("2027-01-05T23:40"))

        assertEquals(at("2027-01-06T00:00"), booking.period.endAt)
    }

    @Test
    fun `BR-34 BR-35 BR-36 이미 끝난 예약은 취소도 조기 종료도 할 수 없다`() {
        val finished = listOf(BookingStatus.REJECTED, BookingStatus.CANCELLED, BookingStatus.EXPIRED).map { it to onStart } +
            (BookingStatus.CONFIRMED to at("2027-01-05T12:00:00"))
        for ((status, now) in finished) {
            assertRejected(INVALID_BOOKING_STATUS) { booking(status).cancel(booker, now) }
            assertRejected(INVALID_BOOKING_STATUS) { booking(status).cancelByAdmin(admin, reason, now) }
            assertRejected(INVALID_BOOKING_STATUS) { booking(status).returnEarly(booker, now) }
            assertRejected(INVALID_BOOKING_STATUS) { booking(status).endEarly(admin, reason, now) }
        }
        assertRejected(INVALID_BOOKING_STATUS) { booking(BookingStatus.CANCELLED).cancel(booker, beforeStart) }
    }

    @ParameterizedTest
    @EnumSource
    internal fun `BR-34 BR-35 BR-36 BR-43 본인 여부를 상태보다 먼저 확인한다`(status: BookingStatus) {
        val self = Actor(BOOKER, Role.ADMIN)

        assertRejected(NOT_BOOKER) { booking(status).cancel(admin, onStart) }
        assertRejected(NOT_BOOKER) { booking(status).returnEarly(admin, beforeStart) }
        assertRejected(OWN_BOOKING_NOT_ALLOWED) { booking(status).cancelByAdmin(self, reason, onStart) }
        assertRejected(OWN_BOOKING_NOT_ALLOWED) { booking(status).endEarly(self, reason, beforeStart) }
    }
}
