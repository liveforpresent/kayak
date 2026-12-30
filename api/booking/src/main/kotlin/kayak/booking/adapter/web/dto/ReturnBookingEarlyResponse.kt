package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.ReturnBookingEarlyResult
import kayak.booking.domain.BookingDisplayStatus
import java.time.OffsetDateTime

/** [endAt]은 앞당긴 종료 시각이다. */
internal data class ReturnBookingEarlyResponse(
    val id: String,
    val status: BookingDisplayStatus,
    val endAt: OffsetDateTime,
    val version: Long,
) {
    companion object {
        fun from(result: ReturnBookingEarlyResult): ReturnBookingEarlyResponse = ReturnBookingEarlyResponse(
            result.id.value.toString(),
            result.status,
            result.endAt.inKorea(),
            result.version,
        )
    }
}
