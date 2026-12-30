package kayak.booking.application.dto

import kayak.booking.domain.BookingId
import kayak.member.domain.Actor
import kayak.place.domain.PlaceId
import java.time.Instant

/**
 * 바꾸지 않을 항목도 지금 값으로 담는다. [expectedVersion]은 예약자가 본 예약의 버전이다(BR-42).
 * [reapprovalConfirmed]는 확정이 승인 대기로 바뀐다는 안내를 확인했는지다(BR-31).
 */
internal data class ChangeBookingCommand(
    val actor: Actor,
    val bookingId: BookingId,
    val expectedVersion: Long,
    val placeId: PlaceId,
    val startAt: Instant,
    val endAt: Instant,
    val title: String,
    val purpose: String,
    val attendeeCount: Int,
    val reapprovalConfirmed: Boolean,
)
