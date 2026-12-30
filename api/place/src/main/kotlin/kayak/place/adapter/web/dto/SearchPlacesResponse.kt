package kayak.place.adapter.web.dto

import kayak.place.application.dto.SearchPlacesResult
import kayak.place.domain.PlaceStatus

internal data class SearchPlacesResponse(val places: List<Place>) {
    /**
     * [status]가 `MAINTENANCE`이면 점검 중이라 예약할 수 없다. [operatingHours]가 null이면 24시간이다.
     * [version]은 설정을 바꿀 때 보내는 값이며 관리자가 아니면 null이다.
     */
    data class Place(
        val id: String,
        val name: String,
        val building: String,
        val floor: Int,
        val capacity: Int,
        val amenities: List<String>,
        val operatingHours: OperatingHours?,
        val maxBookingMinutes: Int?,
        val requiresApproval: Boolean,
        val status: PlaceStatus,
        val note: String?,
        val version: Long?,
    )

    /** `08:00` 형식이며 하루의 끝은 `24:00`이다. */
    data class OperatingHours(val start: String, val end: String)

    companion object {
        fun from(result: SearchPlacesResult): SearchPlacesResponse = SearchPlacesResponse(result.places.map { it.toPlace() })

        private fun SearchPlacesResult.Item.toPlace() = Place(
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
            version,
        )

        private fun time(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)
    }
}
