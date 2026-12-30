package kayak.place.application.dto

import kayak.member.domain.Actor

/** null이거나 비어 있는 조건은 쓰지 않는다. [amenities]는 모두 갖춘 장소를 찾는다. */
internal data class SearchPlacesQuery(
    val actor: Actor,
    val building: String?,
    val floor: Int?,
    val attendeeCount: Int?,
    val amenities: List<String>,
)
