package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.GetPlaceScheduleResult
import kayak.booking.domain.BookingDisplayStatus
import java.time.LocalDate
import java.time.OffsetDateTime

internal data class GetPlaceScheduleResponse(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val bookings: List<ScheduledBooking>,
) {
    /** 구성원이 타인의 예약을 보면 [details]가 null이다. */
    data class ScheduledBooking(
        val startAt: OffsetDateTime,
        val endAt: OffsetDateTime,
        val bookerName: String,
        val details: BookingDetails?,
    )

    data class BookingDetails(
        val id: String,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val status: BookingDisplayStatus,
        val version: Long,
    )

    companion object {
        fun from(result: GetPlaceScheduleResult): GetPlaceScheduleResponse =
            GetPlaceScheduleResponse(result.startDate, result.endDate, result.bookings.map { it.toBooking() })

        private fun GetPlaceScheduleResult.Item.toBooking() =
            ScheduledBooking(startAt.inKorea(), endAt.inKorea(), bookerName, details?.toDetails())

        private fun GetPlaceScheduleResult.Details.toDetails() =
            BookingDetails(id.value.toString(), title, purpose, attendeeCount, status, version)
    }
}
