package kayak.booking.domain

import kayak.booking.domain.BookingFixture.assertRejected
import kayak.booking.domain.BookingFixture.period
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class BookingPeriodTest {
    @Test
    fun `BR-11 30분 경계에서 시작하고 끝나는 30분 이상은 허용한다`() {
        assertEquals(90, period("10:00~11:30").minutes)
        assertEquals(30, period("10:00~10:30").minutes)
    }

    @ParameterizedTest
    @ValueSource(strings = ["10:15~11:00", "10:00~11:15", "10:00~10:00", "11:00~10:00", "10:00:30~11:00", "10:00~11:00:00.001"])
    fun `BR-11 30분 경계가 아니거나 최소 길이보다 짧으면 거절한다`(text: String) {
        assertRejected(BookingErrorCode.INVALID_BOOKING_TIME) { period(text) }
    }

    @Test
    fun `BR-12 종료 시각은 예약 시간에 포함하지 않는다`() {
        val booking = period("10:00~11:00")

        assertTrue(booking.overlaps(period("10:30~11:30")))
        assertTrue(booking.overlaps(period("09:00~12:00")))
        assertFalse(booking.overlaps(period("11:00~12:00")))
        assertFalse(booking.overlaps(period("09:00~10:00")))
    }
}
