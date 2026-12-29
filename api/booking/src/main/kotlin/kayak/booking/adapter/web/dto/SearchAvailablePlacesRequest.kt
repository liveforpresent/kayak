package kayak.booking.adapter.web.dto

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Pattern
import kayak.booking.application.dto.SearchAvailablePlacesQuery
import java.time.OffsetDateTime

/** 장소 조건은 장소 탐색(`GET /api/places`)과 같다. PostgreSQL의 text에는 NUL 문자를 넣을 수 없다. */
internal data class SearchAvailablePlacesRequest(
    val startAt: OffsetDateTime,
    val endAt: OffsetDateTime,
    @field:Pattern(regexp = WITHOUT_NUL)
    val building: String?,
    val floor: Int?,
    @field:Min(1)
    val attendeeCount: Int?,
    val amenities: List<@Pattern(regexp = WITHOUT_NUL) String>?,
) {
    fun toQuery(): SearchAvailablePlacesQuery = SearchAvailablePlacesQuery(
        startAt.toInstant(),
        endAt.toInstant(),
        building?.takeIf { it.isNotBlank() },
        floor,
        attendeeCount,
        amenities.orEmpty().filter { it.isNotBlank() },
    )

    private companion object {
        const val WITHOUT_NUL = "[^\\x00]*"
    }
}
