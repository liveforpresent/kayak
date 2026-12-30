package kayak.booking.domain

import kayak.place.domain.PlaceId
import java.time.Instant

/** 예약자가 요청한 변경 후의 내용. 시간은 다른 확인을 마친 뒤 검사하도록 [BookingPeriod]로 만들지 않고 둔다. */
internal data class BookingChange(
    val placeId: PlaceId,
    val startAt: Instant,
    val endAt: Instant,
    val content: BookingContent,
    val attendeeCount: Int,
)
