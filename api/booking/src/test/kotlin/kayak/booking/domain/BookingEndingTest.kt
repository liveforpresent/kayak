package kayak.booking.domain

import kayak.booking.domain.BookingErrorCode.INVALID_BOOKING_STATUS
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
import org.junit.jupiter.params.provider.EnumSource

class BookingEndingTest {
    private val booker = Actor(BOOKER, Role.MEMBER)
    private val admin = Actor(OTHER_BOOKER, Role.ADMIN)
    private val reason = ProcessingReason.of("긴급 점검")
    private val beforeStart = at("2027-01-05T09:59:59.999")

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
}
