package kayak.place.application.dto

import kayak.place.domain.PlaceId
import kayak.place.domain.PlaceStatus

internal data class ChangePlaceSettingsResult(
    val id: PlaceId,
    val status: PlaceStatus,
    val operatingHours: Hours?,
    val maxBookingMinutes: Int?,
    val capacity: Int,
    val requiresApproval: Boolean,
    val version: Long,
) {
    data class Hours(val start: String, val end: String)
}
