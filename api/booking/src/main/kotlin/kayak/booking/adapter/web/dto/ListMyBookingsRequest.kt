package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.ListMyBookingsQuery
import kayak.booking.domain.BookingListPeriod
import kayak.booking.domain.BookingPage
import kayak.member.domain.Actor

/** [page]는 0부터 센다. 보내지 않으면 예정된 예약의 첫 페이지다. */
internal data class ListMyBookingsRequest(
    val period: BookingListPeriod?,
    val page: Int?,
    val size: Int?,
) {
    fun toQuery(actor: Actor): ListMyBookingsQuery = ListMyBookingsQuery(
        actor.id,
        period ?: BookingListPeriod.UPCOMING,
        page ?: 0,
        size ?: BookingPage.DEFAULT_SIZE,
    )
}
