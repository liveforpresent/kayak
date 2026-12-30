package kayak.booking.application.dto

import kayak.booking.domain.BookingAction
import java.time.Instant

internal data class GetBookingHistoryResult(val changes: List<Item>) {
    /** [actorName]이 null이면 시스템이 만료한 것이다. [before]와 [after]에는 바뀐 항목만 저장된 형식으로 있다. */
    data class Item(
        val actorName: String?,
        val changedAt: Instant,
        val action: BookingAction,
        val reason: String?,
        val before: Map<String, Any?>,
        val after: Map<String, Any?>,
    )
}
