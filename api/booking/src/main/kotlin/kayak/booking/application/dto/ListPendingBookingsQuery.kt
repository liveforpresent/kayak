package kayak.booking.application.dto

import kayak.member.domain.Actor

internal data class ListPendingBookingsQuery(val actor: Actor, val page: Int, val size: Int)
