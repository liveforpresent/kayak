package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.ListPendingBookingsQuery
import kayak.booking.domain.BookingPage
import kayak.member.domain.Actor

/** [page]는 0부터 센다. */
internal data class ListPendingBookingsRequest(val page: Int?, val size: Int?) {
    fun toQuery(actor: Actor): ListPendingBookingsQuery =
        ListPendingBookingsQuery(actor, page ?: 0, size ?: BookingPage.DEFAULT_SIZE)
}
