package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.ListPendingBookingsResult
import java.time.OffsetDateTime

/** [totalCount]는 모든 페이지를 합친 건수다. */
internal data class ListPendingBookingsResponse(
    val bookings: List<PendingBooking>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
) {
    /** [bookedByMe]가 true이면 본인 예약이라 승인도 거절도 할 수 없다. */
    data class PendingBooking(
        val id: String,
        val placeId: String,
        val placeName: String,
        val building: String,
        val floor: Int,
        val startAt: OffsetDateTime,
        val endAt: OffsetDateTime,
        val bookerName: String,
        val bookedByMe: Boolean,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val createdAt: OffsetDateTime,
        val version: Long,
    )

    companion object {
        fun from(result: ListPendingBookingsResult): ListPendingBookingsResponse = ListPendingBookingsResponse(
            result.bookings.map { it.toBooking() },
            result.page,
            result.size,
            result.totalCount,
        )

        private fun ListPendingBookingsResult.Item.toBooking() = PendingBooking(
            id.value.toString(),
            placeId.value,
            placeName,
            building,
            floor,
            startAt.inKorea(),
            endAt.inKorea(),
            bookerName,
            bookedByMe,
            title,
            purpose,
            attendeeCount,
            createdAt.inKorea(),
            version,
        )
    }
}
