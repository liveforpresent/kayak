package kayak.booking.application.dto

import kayak.booking.domain.BookingDisplayStatus
import kayak.booking.domain.BookingId
import java.time.Instant

/** [endAt]은 앞당긴 종료 시각이다. */
internal data class ReturnBookingEarlyResult(
    val id: BookingId,
    val status: BookingDisplayStatus,
    val endAt: Instant,
    val version: Long,
)
