package kayak.booking.application.dto

import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingId
import kayak.place.domain.PlaceId
import java.time.Instant

internal data class ChangeBookingResult(
    val id: BookingId,
    val placeId: PlaceId,
    val startAt: Instant,
    val endAt: Instant,
    val title: String,
    val purpose: String,
    val attendeeCount: Int,
    val status: BookingDisplayStatus,
    val createdAt: Instant,
    val version: Long,
)
