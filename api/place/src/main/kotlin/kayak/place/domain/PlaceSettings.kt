package kayak.place.domain

/** 관리자가 바꿀 수 있는 설정(BR-08). [operatingHours]가 null이면 24시간, [maxBookingMinutes]가 null이면 제한이 없다. */
internal data class PlaceSettings(
    val status: PlaceStatus,
    val operatingHours: OperatingHours?,
    val maxBookingMinutes: Int?,
    val capacity: Int,
    val requiresApproval: Boolean,
) {
    init {
        requireValidSetting(capacity >= 1) { "정원은 1명 이상이어야 합니다: $capacity" }
        requireValidSetting(maxBookingMinutes == null || maxBookingMinutes >= 30) {
            "최대 시간은 30분 이상이어야 합니다: $maxBookingMinutes"
        }
    }
}
