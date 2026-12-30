package kayak.place.application.dto

import kayak.place.domain.PlaceId
import kayak.place.domain.PlaceStatus

internal data class SearchPlacesResult(val places: List<Item>) {
    /** [version]은 설정을 바꿀 수 있는 관리자에게만 있다. */
    data class Item(
        val id: PlaceId,
        val name: String,
        val building: String,
        val floor: Int,
        val capacity: Int,
        val amenities: List<String>,
        val openMinute: Int?,
        val closeMinute: Int?,
        val maxBookingMinutes: Int?,
        val requiresApproval: Boolean,
        val status: PlaceStatus,
        val note: String?,
        val version: Long?,
    )
}
