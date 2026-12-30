package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.RejectBookingResult
import kayak.booking.domain.BookingDisplayStatus

internal data class RejectBookingResponse(val id: String, val status: BookingDisplayStatus, val version: Long) {
    companion object {
        fun from(result: RejectBookingResult): RejectBookingResponse =
            RejectBookingResponse(result.id.value.toString(), result.status, result.version)
    }
}
