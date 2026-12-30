package kayak.booking.application.dto

import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingId

internal data class CancelBookingResult(val id: BookingId, val status: BookingDisplayStatus, val version: Long)
