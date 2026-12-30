package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.ListMyBookingsResult
import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingEarlyEnd
import java.time.OffsetDateTime

/** [totalCount]는 모든 페이지를 합친 건수다. */
internal data class ListMyBookingsResponse(
    val bookings: List<Booking>,
    val page: Int,
    val size: Int,
    val totalCount: Long,
) {
    /** [reason]은 관리자가 거절, 취소, 조기 종료하며 남긴 사유다. [earlyEnd]는 일찍 끝났을 때의 이유다. 없으면 null이다. */
    data class Booking(
        val id: String,
        val placeId: String,
        val placeName: String,
        val building: String,
        val floor: Int,
        val startAt: OffsetDateTime,
        val endAt: OffsetDateTime,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val status: BookingDisplayStatus,
        val reason: String?,
        val earlyEnd: BookingEarlyEnd?,
        val createdAt: OffsetDateTime,
        val version: Long,
    )

    companion object {
        fun from(result: ListMyBookingsResult): ListMyBookingsResponse = ListMyBookingsResponse(
            result.bookings.map { it.toBooking() },
            result.page,
            result.size,
            result.totalCount,
        )

        private fun ListMyBookingsResult.Item.toBooking() = Booking(
            id.value.toString(),
            placeId.value,
            placeName,
            building,
            floor,
            startAt.inKorea(),
            endAt.inKorea(),
            title,
            purpose,
            attendeeCount,
            status,
            reason,
            earlyEnd,
            createdAt.inKorea(),
            version,
        )
    }
}
