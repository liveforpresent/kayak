package kayak.booking.application.dto

import kayak.member.domain.Actor
import kayak.place.domain.PlaceId
import java.time.LocalDate

/** 날짜는 둘 다 null이면 오늘이다. [includeInactive]는 거절, 취소, 만료된 예약도 포함하며 관리자만 쓸 수 있다. */
internal data class GetPlaceScheduleQuery(
    val actor: Actor,
    val placeId: PlaceId,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val includeInactive: Boolean,
)
