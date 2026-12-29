package kayak.booking.domain

import kayak.booking.domain.BookingFixture.assertRejected
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class BookingContentTest {
    @Test
    fun `BR-23 TC-29 앞뒤 공백을 지우고 저장한다`() {
        val content = BookingContent.of("  주간 회의 ", "\n진행 상황 공유\t")

        assertEquals("주간 회의", content.title)
        assertEquals("진행 상황 공유", content.purpose)
    }

    @ParameterizedTest
    @ValueSource(strings = ["", " ", "\t\n", "가\u0000나"])
    fun `BR-23 TC-29 제목이나 목적이 비었거나 NUL 문자가 있으면 거절한다`(text: String) {
        assertRejected(BookingErrorCode.INVALID_REQUEST) { BookingContent.of(text, "목적") }
        assertRejected(BookingErrorCode.INVALID_REQUEST) { BookingContent.of("제목", text) }
    }

    @Test
    fun `BR-23 제목은 100자, 목적은 1000자까지 허용한다`() {
        val emoji = "\uD83D\uDE00"
        BookingContent.of(" " + emoji.repeat(100) + " ", "가".repeat(1000))

        assertRejected(BookingErrorCode.INVALID_REQUEST) { BookingContent.of("가".repeat(101), "목적") }
        assertRejected(BookingErrorCode.INVALID_REQUEST) { BookingContent.of("제목", "가".repeat(1001)) }
    }
}
