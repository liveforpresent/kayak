package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.bookingIdOf
import kayak.booking.application.dto.ApproveBookingCommand
import kayak.member.domain.Actor

internal data class ApproveBookingRequest(val expectedVersion: Long) {
    fun toCommand(actor: Actor, bookingId: String): ApproveBookingCommand =
        ApproveBookingCommand(actor, bookingIdOf(bookingId), expectedVersion)
}
