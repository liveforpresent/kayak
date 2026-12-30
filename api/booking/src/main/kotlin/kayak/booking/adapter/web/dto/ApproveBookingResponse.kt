package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.ApproveBookingResult
import kayak.booking.domain.BookingDisplayStatus

internal data class ApproveBookingResponse(val id: String, val status: BookingDisplayStatus, val version: Long) {
    companion object {
        fun from(result: ApproveBookingResult): ApproveBookingResponse =
            ApproveBookingResponse(result.id.value.toString(), result.status, result.version)
    }
}
