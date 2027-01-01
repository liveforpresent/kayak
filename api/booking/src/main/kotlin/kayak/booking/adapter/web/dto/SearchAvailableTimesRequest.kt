package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.SearchAvailableTimesQuery
import kayak.member.domain.Actor
import kayak.place.domain.PlaceId
import java.time.LocalDate

/** [date]는 시작 시각의 한국 날짜다. */
internal data class SearchAvailableTimesRequest(val date: LocalDate, val durationMinutes: Int) {
    fun toQuery(actor: Actor, placeId: String): SearchAvailableTimesQuery =
        SearchAvailableTimesQuery(actor.id, PlaceId(placeId), date, durationMinutes)
}
