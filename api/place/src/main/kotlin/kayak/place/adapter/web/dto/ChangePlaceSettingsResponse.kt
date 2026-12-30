package kayak.place.adapter.web.dto

import kayak.place.application.dto.ChangePlaceSettingsResult
import kayak.place.domain.PlaceStatus

internal data class ChangePlaceSettingsResponse(
    val id: String,
    val status: PlaceStatus,
    val operatingHours: OperatingHours?,
    val maxBookingMinutes: Int?,
    val capacity: Int,
    val requiresApproval: Boolean,
    val version: Long,
) {
    data class OperatingHours(val start: String, val end: String)

    companion object {
        fun from(result: ChangePlaceSettingsResult): ChangePlaceSettingsResponse = ChangePlaceSettingsResponse(
            result.id.value,
            result.status,
            result.operatingHours?.let { OperatingHours(it.start, it.end) },
            result.maxBookingMinutes,
            result.capacity,
            result.requiresApproval,
            result.version,
        )
    }
}
