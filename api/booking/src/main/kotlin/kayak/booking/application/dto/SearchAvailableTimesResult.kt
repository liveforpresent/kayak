package kayak.booking.application.dto

import java.time.Instant

/** [checkedAt]은 신청할 수 있는지 판단한 시각이다. */
internal data class SearchAvailableTimesResult(val checkedAt: Instant, val times: List<Item>) {
    data class Item(val startAt: Instant, val endAt: Instant)
}
