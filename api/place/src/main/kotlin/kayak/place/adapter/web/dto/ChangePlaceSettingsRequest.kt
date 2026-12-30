package kayak.place.adapter.web.dto

import com.fasterxml.jackson.annotation.JsonProperty
import kayak.member.domain.Actor
import kayak.place.application.dto.ChangePlaceSettingsCommand
import kayak.place.domain.PlaceId

/**
 * 바꾸지 않을 항목도 지금 값으로 모두 보낸다. 값의 기준은 도메인이 검사한다(BR-07, BR-08).
 * null이 24시간이나 제한 없음을 뜻하는 항목은 빠뜨린 것과 구분하도록 필수로 받는다.
 */
internal data class ChangePlaceSettingsRequest(
    val expectedVersion: Long,
    val status: String,
    @param:JsonProperty(required = true)
    val operatingHours: OperatingHours?,
    @param:JsonProperty(required = true)
    val maxBookingMinutes: Int?,
    val capacity: Int,
    val requiresApproval: Boolean,
) {
    /** `08:00` 형식이며 하루의 끝은 `24:00`이다. */
    data class OperatingHours(val start: String, val end: String)

    fun toCommand(actor: Actor, placeId: String): ChangePlaceSettingsCommand = ChangePlaceSettingsCommand(
        actor,
        PlaceId(placeId),
        expectedVersion,
        status,
        operatingHours?.let { ChangePlaceSettingsCommand.OperatingHoursData(it.start, it.end) },
        maxBookingMinutes,
        capacity,
        requiresApproval,
    )
}
