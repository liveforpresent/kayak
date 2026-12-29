package kayak.booking.domain

import kayak.booking.domain.BookingErrorCode.INVALID_REQUEST
import kayak.booking.domain.BookingErrorCode.INVALID_SEARCH_PERIOD
import kayak.booking.domain.BookingErrorCode.QUERY_LIMIT_EXCEEDED
import kayak.booking.domain.BookingFixture.assertRejected
import kayak.booking.domain.BookingFixture.at
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class SchedulePeriodTest {
    private val monday = LocalDate.of(2027, 1, 4)

    @Test
    fun `BR-44 TC-33 종료일까지 세어 31일까지 볼 수 있다`() {
        SchedulePeriod.requireValidInput(monday, monday.plusDays(30))
        assertRejected(QUERY_LIMIT_EXCEEDED) { SchedulePeriod.requireValidInput(monday, monday.plusDays(31)) }
    }

    @Test
    fun `BR-44 시작일과 종료일 중 하나만 있으면 거절한다`() {
        SchedulePeriod.requireValidInput(null, null)
        assertRejected(INVALID_REQUEST) { SchedulePeriod.requireValidInput(monday, null) }
        assertRejected(INVALID_REQUEST) { SchedulePeriod.requireValidInput(null, monday) }
    }

    @Test
    fun `BR-44 종료일이 시작일보다 빠르면 거절한다`() {
        assertEquals(monday, SchedulePeriod(monday, monday).endDate)
        assertRejected(INVALID_SEARCH_PERIOD) { SchedulePeriod(monday, monday.minusDays(1)) }
    }

    @Test
    fun `BR-10 BR-44 TC-33 생략하면 한국 날짜로 오늘이고, 종료일의 자정까지 포함한다`() {
        val today = SchedulePeriod.of(null, null, now = at("2027-01-05T08:00"))
        assertEquals(LocalDate.of(2027, 1, 5), today.startDate)
        assertEquals(at("2027-01-05T00:00"), today.startAt)
        assertEquals(at("2027-01-06T00:00"), today.endAt)
    }
}
