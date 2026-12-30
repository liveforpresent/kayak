package kayak.booking.application.dto

import kayak.booking.domain.BookingId
import kayak.member.domain.Actor

/** 예약자는 내용이 바뀌었어도 반납할 수 있어 버전을 받지 않는다(BR-42). */
internal data class ReturnBookingEarlyCommand(val actor: Actor, val bookingId: BookingId)
