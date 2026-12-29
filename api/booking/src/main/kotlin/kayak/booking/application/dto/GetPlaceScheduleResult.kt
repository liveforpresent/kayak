package kayak.booking.application.dto

import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingId
import java.time.Instant
import java.time.LocalDate

internal data class GetPlaceScheduleResult(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val bookings: List<Item>,
) {
    /** [details]는 예약자 본인과 관리자에게만 있다(BR-04). */
    data class Item(
        val startAt: Instant,
        val endAt: Instant,
        val bookerName: String,
        val details: Details?,
    )

    data class Details(
        val id: BookingId,
        val title: String,
        val purpose: String,
        val attendeeCount: Int,
        val status: BookingDisplayStatus,
        val version: Long,
    )
}
