package kayak.place.application.dto

import kayak.place.domain.PlaceId
import kayak.place.domain.PlaceStatus

internal data class SearchPlacesResult(val places: List<Item>) {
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
    )
}
