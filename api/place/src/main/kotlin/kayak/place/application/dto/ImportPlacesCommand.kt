package kayak.place.application.dto

/** 자료형은 확인했지만 값은 아직 검사하지 않은 장소 데이터. */
internal data class ImportPlacesCommand(val places: List<PlaceData>) {
    /** [position]은 파일에서 몇 번째 장소인지 나타낸다. 1부터 센다. */
    data class PlaceData(
        val position: Int,
        val id: String,
        val name: String,
        val building: String,
        val floor: Int,
        val capacity: Int,
        val amenities: List<String>,
        val operatingHours: OperatingHoursData?,
        val maxBookingMinutes: Int?,
        val requiresApproval: Boolean,
        val status: String,
        val note: String?,
    )

    data class OperatingHoursData(val start: String, val end: String)
}
