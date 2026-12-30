package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.ChangeBookingResult
import kayak.booking.domain.BookingDisplayStatus
import java.time.OffsetDateTime

internal data class ChangeBookingResponse(
    val id: String,
    val placeId: String,
    val startAt: OffsetDateTime,
    val endAt: OffsetDateTime,
    val title: String,
    val purpose: String,
    val attendeeCount: Int,
    val status: BookingDisplayStatus,
    val createdAt: OffsetDateTime,
    val version: Long,
) {
    companion object {
        fun from(result: ChangeBookingResult): ChangeBookingResponse = ChangeBookingResponse(
            result.id.value.toString(),
            result.placeId.value,
            result.startAt.inKorea(),
            result.endAt.inKorea(),
            result.title,
            result.purpose,
            result.attendeeCount,
            result.status,
            result.createdAt.inKorea(),
            result.version,
        )
    }
}
