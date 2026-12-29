package kayak.booking.application

import kayak.booking.domain.BookingListPeriod
import kayak.member.domain.MemberId

internal data class ListMyBookingsQuery(
    val bookerId: MemberId,
    val period: BookingListPeriod,
    val page: Int,
    val size: Int,
)
