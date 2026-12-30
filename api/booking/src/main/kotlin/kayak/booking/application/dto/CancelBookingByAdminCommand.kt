package kayak.booking.application.dto

import kayak.booking.domain.BookingId
import kayak.member.domain.Actor

/** [expectedVersion]은 관리자가 본 예약의 버전이다(BR-42). */
internal data class CancelBookingByAdminCommand(
    val actor: Actor,
    val bookingId: BookingId,
    val expectedVersion: Long,
    val reason: String,
)
