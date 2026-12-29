package kayak.place.domain

/** 예약을 판단하는 데 필요한 장소 설정. booking에 공개한다. null의 뜻은 [Place]와 같다. */
data class BookingTerms(
    val capacity: Int,
    val operatingHours: OperatingHours?,
    val maxBookingMinutes: Int?,
    val requiresApproval: Boolean,
    val inMaintenance: Boolean,
)
