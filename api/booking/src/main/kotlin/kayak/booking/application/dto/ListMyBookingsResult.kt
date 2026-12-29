package kayak.booking.application.dto

import kayak.booking.domain.BookingDisplayStatus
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
        val createdAt: Instant,
        val version: Long,
    )
}
