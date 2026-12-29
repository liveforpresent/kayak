package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.GetPlaceScheduleQuery
import kayak.member.domain.Actor
import kayak.place.domain.PlaceId
import java.time.LocalDate

/** 날짜는 한국 날짜이고 둘 다 생략하면 오늘이다. [includeInactive]는 관리자만 쓸 수 있다. */
internal data class GetPlaceScheduleRequest(
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val includeInactive: Boolean?,
) {
    fun toQuery(actor: Actor, placeId: String): GetPlaceScheduleQuery =
        GetPlaceScheduleQuery(actor, PlaceId(placeId), startDate, endDate, includeInactive ?: false)
}
