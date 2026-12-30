package kayak.place.adapter.web.dto

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Pattern
import kayak.member.domain.Actor
import kayak.place.application.dto.SearchPlacesQuery

/** PostgreSQL의 text에는 NUL 문자를 넣을 수 없어 글자 조건은 미리 거절한다. */
internal data class SearchPlacesRequest(
    @field:Pattern(regexp = WITHOUT_NUL)
    val building: String?,
    val floor: Int?,
    @field:Min(1)
    val attendeeCount: Int?,
    val amenities: List<@Pattern(regexp = WITHOUT_NUL) String>?,
) {
    /** 빈 값(`building=`)은 조건이 없는 것으로 본다. 숫자는 Spring이 null로 바꾼다. */
    fun toQuery(actor: Actor): SearchPlacesQuery = SearchPlacesQuery(
        actor,
        building?.takeIf { it.isNotBlank() },
        floor,
        attendeeCount,
        amenities.orEmpty().filter { it.isNotBlank() },
    )

    private companion object {
        const val WITHOUT_NUL = "[^\\x00]*"
    }
}
