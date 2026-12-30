package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.GetBookingResult
import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingEarlyEnd
import java.time.OffsetDateTime

/**
 * [bookedByMe]가 true이면 본인 예약이라 관리자 기능으로 처리할 수 없다.
 * [reason]은 관리자가 거절, 취소, 조기 종료하며 남긴 사유다. [earlyEnd]는 일찍 끝났을 때의 이유다. 없으면 null이다.
 */
internal data class GetBookingResponse(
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
    val status: BookingDisplayStatus,
    val reason: String?,
    val earlyEnd: BookingEarlyEnd?,
    val createdAt: OffsetDateTime,
    val version: Long,
) {
    companion object {
        fun from(result: GetBookingResult): GetBookingResponse = GetBookingResponse(
            result.id.value.toString(),
            result.placeId.value,
            result.placeName,
            result.building,
            result.floor,
            result.startAt.inKorea(),
            result.endAt.inKorea(),
            result.bookerName,
            result.bookedByMe,
            result.title,
            result.purpose,
            result.attendeeCount,
            result.status,
            result.reason,
            result.earlyEnd,
            result.createdAt.inKorea(),
            result.version,
        )
    }
}
