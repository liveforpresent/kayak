package kayak.booking.application.dto

import kayak.place.domain.PlaceId

internal data class SearchAvailablePlacesResult(val places: List<Item>) {
    /** 항목은 장소 탐색(UC-12)과 같다. */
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
        val status: String,
        val note: String?,
    )
}
