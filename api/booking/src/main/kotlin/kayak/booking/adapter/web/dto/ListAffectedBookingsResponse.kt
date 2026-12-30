package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.ListAffectedBookingsResult
import kayak.booking.domain.BookingDisplayStatus
import java.time.OffsetDateTime

/** [totalCount]는 모든 페이지를 합친 건수다. */
internal data class ListAffectedBookingsResponse(
    val bookings: List<AffectedBooking>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
) {
    /** [bookedByMe]가 true이면 본인 예약이라 관리자 기능으로 처리할 수 없다. */
    data class AffectedBooking(
        val id: String,
        val startAt: OffsetDateTime,
        val endAt: OffsetDateTime,
        val bookerName: String,
        val bookedByMe: Boolean,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val status: BookingDisplayStatus,
        val version: Long,
    )

    companion object {
        fun from(result: ListAffectedBookingsResult): ListAffectedBookingsResponse = ListAffectedBookingsResponse(
            result.bookings.map { it.toBooking() },
            result.page,
            result.size,
            result.totalCount,
        )

        private fun ListAffectedBookingsResult.Item.toBooking() = AffectedBooking(
            id.value.toString(),
            startAt.inKorea(),
            endAt.inKorea(),
            bookerName,
            bookedByMe,
            title,
            purpose,
            attendeeCount,
            status,
            version,
        )
    }
}
