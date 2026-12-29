package kayak.booking.domain

import kayak.member.domain.MemberId
import java.time.Instant

/** 예약의 변경 이력. [actorId]가 null이면 시스템이고, [before]와 [after]에는 바뀐 항목만 담는다(BR-40). */
internal data class BookingHistory(
    val bookingId: BookingId,
    val actorId: MemberId?,
    val action: BookingAction,
    val reason: String?,
    val before: Map<String, Any?>,
    val after: Map<String, Any?>,
    val occurredAt: Instant,
)
