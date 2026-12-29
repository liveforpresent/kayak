package kayak.booking.application.dto

import java.time.Instant

/** null이거나 비어 있는 장소 조건은 쓰지 않는다. [amenities]는 모두 갖춘 장소를 찾는다. */
internal data class SearchAvailablePlacesQuery(
    val startAt: Instant,
    val endAt: Instant,
    val building: String?,
    val floor: Int?,
    val attendeeCount: Int?,
    val amenities: List<String>,
)
