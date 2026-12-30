package kayak.place.application.dto

import java.time.Instant

internal data class GetPlaceHistoryResult(val changes: List<Item>) {
    /** [before]와 [after]에는 바뀐 항목만 있다. */
    data class Item(
        val actorName: String,
        val changedAt: Instant,
        val before: Map<String, Any?>,
        val after: Map<String, Any?>,
    )
}
