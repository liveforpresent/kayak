package kayak.booking.application.dto

import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingEarlyEnd
import kayak.booking.domain.BookingId
import kayak.place.domain.PlaceId
import java.time.Instant

/** [totalCount]는 모든 페이지를 합친 건수다. */
internal data class ListMyBookingsResult(
    val bookings: List<Item>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
) {
    /** [reason]은 관리자가 거절, 취소, 조기 종료하며 남긴 사유다. [earlyEnd]는 일찍 끝났을 때의 이유다. 없으면 null이다(BR-40, BR-45). */
    data class Item(
        val id: BookingId,
        val placeId: PlaceId,
        val placeName: String,
        val building: String,
        val floor: Int,
        val startAt: Instant,
        val endAt: Instant,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val status: BookingDisplayStatus,
        val reason: String?,
        val earlyEnd: BookingEarlyEnd?,
        val createdAt: Instant,
        val version: Long,
    )
}
