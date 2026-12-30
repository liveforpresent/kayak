package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.CancelBookingResult
import kayak.booking.domain.BookingDisplayStatus

internal data class CancelBookingResponse(val id: String, val status: BookingDisplayStatus, val version: Long) {
    companion object {
        fun from(result: CancelBookingResult): CancelBookingResponse =
            CancelBookingResponse(result.id.value.toString(), result.status, result.version)
    }
}
