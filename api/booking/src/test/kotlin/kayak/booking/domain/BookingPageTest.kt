package kayak.booking.domain

import kayak.booking.domain.BookingErrorCode.INVALID_REQUEST
import kayak.booking.domain.BookingErrorCode.QUERY_LIMIT_EXCEEDED
import kayak.booking.domain.BookingFixture.assertRejected
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BookingPageTest {
    @Test
    fun `BR-46 한 페이지는 1건부터 100건까지다`() {
        BookingPage(0, 1)
        BookingPage(0, 100)
        assertRejected(QUERY_LIMIT_EXCEEDED) { BookingPage(0, 101) }
        assertRejected(INVALID_REQUEST) { BookingPage(0, 0) }
    }

    @Test
    fun `BR-46 페이지는 0부터 센다`() {
        assertEquals(0, BookingPage(0, 20).offset)
        assertEquals(20, BookingPage(1, 20).offset)
        assertRejected(INVALID_REQUEST) { BookingPage(-1, 20) }
    }

    @Test
    fun `BR-46 아주 큰 페이지 번호도 넘치지 않는다`() {
        assertEquals(214_748_364_700, BookingPage(Int.MAX_VALUE, 100).offset)
    }
}
