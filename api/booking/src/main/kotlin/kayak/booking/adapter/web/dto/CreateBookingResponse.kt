package kayak.booking.adapter.web.dto

import kayak.booking.application.CreateBookingResult
import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.KOREA
import java.time.Instant
import java.time.OffsetDateTime

/** 시각은 한국 시간으로 보여준다. 예: `2027-01-05T10:00:00+09:00` */
internal data class CreateBookingResponse(
    val id: Long,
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
        fun from(result: CreateBookingResult): CreateBookingResponse = CreateBookingResponse(
            result.id.value,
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

        private fun Instant.inKorea(): OffsetDateTime = atZone(KOREA).toOffsetDateTime()
    }
}
