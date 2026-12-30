package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.CancelBookingByAdminResult
import kayak.booking.domain.BookingDisplayStatus

internal data class CancelBookingByAdminResponse(val id: String, val status: BookingDisplayStatus, val version: Long) {
    companion object {
        fun from(result: CancelBookingByAdminResult): CancelBookingByAdminResponse =
            CancelBookingByAdminResponse(result.id.value.toString(), result.status, result.version)
    }
}
