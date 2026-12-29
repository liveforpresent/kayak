package kayak.booking.adapter.web.dto

import kayak.booking.application.dto.SearchAvailablePlacesResult

internal data class SearchAvailablePlacesResponse(val places: List<AvailablePlace>) {
    /** 항목과 뜻은 장소 탐색(`GET /api/places`)과 같다. */
    data class AvailablePlace(
        val id: String,
        val name: String,
        val building: String,
        val floor: Int,
        val capacity: Int,
        val amenities: List<String>,
        val operatingHours: OperatingHours?,
        val maxBookingMinutes: Int?,
        val requiresApproval: Boolean,
        val status: String,
        val note: String?,
    )

    /** `08:00` 형식이며 하루의 끝은 `24:00`이다. */
    data class OperatingHours(val start: String, val end: String)

    companion object {
        fun from(result: SearchAvailablePlacesResult): SearchAvailablePlacesResponse =
            SearchAvailablePlacesResponse(result.places.map { it.toPlace() })

        private fun SearchAvailablePlacesResult.Item.toPlace() = AvailablePlace(
            id.value,
            name,
            building,
            floor,
            capacity,
            amenities,
            if (openMinute == null || closeMinute == null) null else OperatingHours(time(openMinute), time(closeMinute)),
            maxBookingMinutes,
            requiresApproval,
            status,
            note,
        )

        private fun time(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)
    }
}
