package kayak.place.application.dto

import kayak.member.domain.Actor
import kayak.place.domain.PlaceId

/** 바꾸지 않을 항목도 지금 값으로 담는다. 값은 아직 검사하지 않았다. [expectedVersion]은 관리자가 본 장소의 버전이다(BR-42). */
internal data class ChangePlaceSettingsCommand(
    val actor: Actor,
    val placeId: PlaceId,
    val expectedVersion: Long,
    val status: String,
    val operatingHours: OperatingHoursData?,
    val maxBookingMinutes: Int?,
    val capacity: Int,
    val requiresApproval: Boolean,
) {
    data class OperatingHoursData(val start: String, val end: String)
}
