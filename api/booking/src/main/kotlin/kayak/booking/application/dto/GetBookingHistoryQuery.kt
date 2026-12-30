package kayak.booking.application.dto

import kayak.booking.domain.BookingId
import kayak.member.domain.Actor

internal data class GetBookingHistoryQuery(val actor: Actor, val bookingId: BookingId)
