package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.bookingIdOf
import kayak.booking.application.dto.RejectBookingCommand
import kayak.member.domain.Actor

/** 사유의 필수 여부와 길이는 도메인이 검사한다(BR-26). */
internal data class RejectBookingRequest(val expectedVersion: Long, val reason: String) {
    fun toCommand(actor: Actor, bookingId: String): RejectBookingCommand =
        RejectBookingCommand(actor, bookingIdOf(bookingId), expectedVersion, reason)
}
