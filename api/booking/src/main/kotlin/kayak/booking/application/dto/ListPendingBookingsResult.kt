package kayak.booking.application.dto

import kayak.booking.domain.BookingId
import kayak.place.domain.PlaceId
import java.time.Instant

/** [totalCount]는 모든 페이지를 합친 건수다. */
internal data class ListPendingBookingsResult(
    val bookings: List<Item>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
) {
    /** [bookedByMe]이면 조회한 관리자의 예약이라 승인도 거절도 할 수 없다(BR-24, BR-26). */
    data class Item(
        val id: BookingId,
        val placeId: PlaceId,
        val placeName: String,
        val building: String,
        val floor: Int,
        val startAt: Instant,
        val endAt: Instant,
        val bookerName: String,
        val bookedByMe: Boolean,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val createdAt: Instant,
        val version: Long,
    )
}
