package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.ListAffectedBookingsQuery
import kayak.booking.domain.BookingPage
import kayak.member.domain.Actor
import kayak.place.domain.PlaceId

/** [page]는 0부터 센다. */
internal data class ListAffectedBookingsRequest(val page: Int?, val size: Int?) {
    fun toQuery(actor: Actor, placeId: String): ListAffectedBookingsQuery =
        ListAffectedBookingsQuery(actor, PlaceId(placeId), page ?: 0, size ?: BookingPage.DEFAULT_SIZE)
}
