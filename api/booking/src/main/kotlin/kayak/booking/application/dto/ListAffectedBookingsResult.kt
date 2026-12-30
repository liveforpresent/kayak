package kayak.booking.application.dto

import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingId
import java.time.Instant

/** [totalCount]는 모든 페이지를 합친 건수다. */
internal data class ListAffectedBookingsResult(
    val bookings: List<Item>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
) {
    /** [bookedByMe]이면 조회한 관리자의 예약이라 관리자 기능으로 처리할 수 없다(BR-26, BR-36). */
    data class Item(
        val id: BookingId,
        val startAt: Instant,
        val endAt: Instant,
        val bookerName: String,
        val bookedByMe: Boolean,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val status: BookingDisplayStatus,
        val version: Long,
    )
}
