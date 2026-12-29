package kayak.place.domain

/** 예약할 수 있는 공간과 그 설정. [operatingHours]가 null이면 24시간, [maxBookingMinutes]가 null이면 제한이 없다. */
internal class Place(
    val id: PlaceId,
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
) {
    init {
        // PostgreSQL의 text에는 NUL 문자를 저장할 수 없다.
        requireValidSetting((listOf(id.value, name, building, note.orEmpty()) + amenities).none { '\u0000' in it }) {
            "글자에 NUL 문자가 있습니다."
        }
        requireValidSetting(id.value.isNotBlank()) { "ID가 비어 있습니다." }
        requireValidSetting(name.isNotBlank()) { "이름이 비어 있습니다." }
        requireValidSetting(building.isNotBlank()) { "건물이 비어 있습니다." }
        requireValidSetting(capacity >= 1) { "정원은 1명 이상이어야 합니다: $capacity" }
        requireValidSetting(maxBookingMinutes == null || maxBookingMinutes >= 30) {
            "최대 시간은 30분 이상이어야 합니다: $maxBookingMinutes"
        }
    }

    fun bookingTerms(): BookingTerms =
        BookingTerms(capacity, operatingHours, maxBookingMinutes, requiresApproval, status == PlaceStatus.MAINTENANCE)
}
