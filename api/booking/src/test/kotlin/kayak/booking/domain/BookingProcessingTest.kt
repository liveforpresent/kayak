package kayak.booking.domain

import kayak.booking.domain.BookingErrorCode.INVALID_BOOKING_STATUS
import kayak.booking.domain.BookingErrorCode.INVALID_REQUEST
import kayak.booking.domain.BookingErrorCode.OWN_BOOKING_NOT_ALLOWED
import kayak.booking.domain.BookingErrorCode.PLACE_IN_MAINTENANCE
import kayak.booking.domain.BookingFixture.BOOKER
import kayak.booking.domain.BookingFixture.OTHER_BOOKER
import kayak.booking.domain.BookingFixture.RM_102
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
import org.junit.jupiter.params.provider.ValueSource

class BookingProcessingTest {
    private val admin = Actor(OTHER_BOOKER, Role.ADMIN)
    private val reason = ProcessingReason.of("전사 행사와 겹침")
    private val beforeStart = at("2027-01-05T09:59:59")
    private val onStart = at("2027-01-05T10:00:00")

    private fun booking(status: BookingStatus = BookingStatus.PENDING) = stored(period("10:00~11:00"), status = status)

    @Test
    fun `BR-25 BR-40 승인하면 확정되고 처리자와 처리 시각을 이력에 남긴다`() {
        val booking = booking()

        val history = booking.approve(admin, RM_102, beforeStart)

        assertEquals(BookingStatus.CONFIRMED, booking.status)
        val expected = BookingHistory(
            booking.id, OTHER_BOOKER, BookingAction.APPROVE, null,
            mapOf("status" to "PENDING"), mapOf("status" to "CONFIRMED"), beforeStart,
        )
        assertEquals(expected, history)
    }

    @Test
    fun `BR-26 BR-40 거절하면 사유를 이력에 남긴다`() {
        val booking = booking()

        val history = booking.reject(admin, reason, beforeStart)

        assertEquals(BookingStatus.REJECTED, booking.status)
        val expected = BookingHistory(
            booking.id, OTHER_BOOKER, BookingAction.REJECT, "전사 행사와 겹침",
            mapOf("status" to "PENDING"), mapOf("status" to "REJECTED"), beforeStart,
        )
        assertEquals(expected, history)
    }

    @Test
    fun `BR-25 BR-26 BR-27 시작 시각 정각부터 처리할 수 없다`() {
        val booking = booking()

        assertRejected(INVALID_BOOKING_STATUS) { booking.approve(admin, RM_102, onStart) }
        assertRejected(INVALID_BOOKING_STATUS) { booking.reject(admin, reason, onStart) }
        assertEquals(BookingStatus.PENDING, booking.status)
    }

    @ParameterizedTest
    @EnumSource(names = ["PENDING"], mode = EnumSource.Mode.EXCLUDE)
    internal fun `BR-25 BR-26 승인 대기가 아니면 처리할 수 없다`(status: BookingStatus) {
        assertRejected(INVALID_BOOKING_STATUS) { booking(status).approve(admin, RM_102, beforeStart) }
        assertRejected(INVALID_BOOKING_STATUS) { booking(status).reject(admin, reason, beforeStart) }
    }

    @Test
    fun `BR-24 BR-26 본인 예약은 상태와 관계없이 본인 예약이라는 이유로 거절한다`() {
        val self = Actor(BOOKER, Role.ADMIN)
        for (status in listOf(BookingStatus.PENDING, BookingStatus.CANCELLED)) {
            assertRejected(OWN_BOOKING_NOT_ALLOWED) { booking(status).approve(self, RM_102, beforeStart) }
            assertRejected(OWN_BOOKING_NOT_ALLOWED) { booking(status).reject(self, reason, beforeStart) }
        }
    }

    @Test
    fun `BR-25 BR-37 점검 중이면 승인할 수 없고 상태를 먼저 확인한다`() {
        val inMaintenance = RM_102.copy(inMaintenance = true)

        assertRejected(PLACE_IN_MAINTENANCE) { booking().approve(admin, inMaintenance, beforeStart) }
        assertRejected(INVALID_BOOKING_STATUS) { booking().approve(admin, inMaintenance, onStart) }
    }

    @Test
    fun `BR-26 사유는 앞뒤 공백을 지우고 1000자까지 허용한다`() {
        assertEquals("전사 행사", ProcessingReason.of(" 전사 행사\n").text)
        ProcessingReason.of(" " + "\uD83D\uDE00".repeat(1000) + " ")

        assertRejected(INVALID_REQUEST) { ProcessingReason.of("가".repeat(1001)) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", " ", "\t\n", "가\u0000나"])
    fun `BR-26 사유가 비었거나 NUL 문자가 있으면 거절한다`(text: String) {
        assertRejected(INVALID_REQUEST) { ProcessingReason.of(text) }
    }
}
