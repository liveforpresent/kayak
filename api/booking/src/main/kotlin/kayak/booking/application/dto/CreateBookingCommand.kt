package kayak.booking.application.dto

import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId
import java.time.Instant

/** 예약자는 항상 로그인한 사용자다(BR-01). */
internal data class CreateBookingCommand(
    val bookerId: MemberId,
    val placeId: PlaceId,
    val startAt: Instant,
    val endAt: Instant,
    val title: String,
    val purpose: String,
    val attendeeCount: Int,
)
