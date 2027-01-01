package kayak.booking.application.dto

import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId
import java.time.LocalDate

/** [date]는 시작 시각의 한국 날짜다. */
internal data class SearchAvailableTimesQuery(
    val bookerId: MemberId,
    val placeId: PlaceId,
    val date: LocalDate,
    val durationMinutes: Int,
)
