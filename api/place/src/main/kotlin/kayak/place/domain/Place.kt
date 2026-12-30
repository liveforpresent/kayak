package kayak.place.domain

import kayak.common.DomainException
import kayak.member.domain.MemberId
import java.time.Instant

/** 예약할 수 있는 공간. [version]은 아직 저장하지 않았으면 null이다. */
internal class Place(
    val id: PlaceId,
    val name: String,
    val building: String,
    val floor: Int,
    val amenities: List<String>,
    settings: PlaceSettings,
    val note: String?,
    val version: Long? = null,
) {
    var settings: PlaceSettings = settings
        private set

    init {
        // PostgreSQL의 text에는 NUL 문자를 저장할 수 없다.
        requireValidSetting((listOf(id.value, name, building, note.orEmpty()) + amenities).none { '\u0000' in it }) {
            "글자에 NUL 문자가 있습니다."
        }
        requireValidSetting(id.value.isNotBlank()) { "ID가 비어 있습니다." }
        requireValidSetting(name.isNotBlank()) { "이름이 비어 있습니다." }
        requireValidSetting(building.isNotBlank()) { "건물이 비어 있습니다." }
    }

    fun bookingTerms(): BookingTerms = BookingTerms(
        settings.capacity,
        settings.operatingHours,
        settings.maxBookingMinutes,
        settings.requiresApproval,
        settings.status == PlaceStatus.MAINTENANCE,
    )

    /** 관리자가 본 뒤로 설정이 바뀌지 않았는지(BR-42). */
    fun requireSameVersion(expected: Long) {
        if (version != expected) {
            throw DomainException(PlaceErrorCode.VERSION_MISMATCH, "그 사이 장소 설정이 바뀌었습니다. 다시 확인해 주세요.")
        }
    }

    /** 설정을 바꾸고 이력을 돌려준다. 값이 모두 같으면 바꾸지 않고 null을 돌려준다(BR-08). */
    fun changeSettings(to: PlaceSettings, actorId: MemberId, now: Instant): PlaceHistory? {
        if (to == settings) return null
        val before = settings.toValues()
        val after = to.toValues()
        val changed = before.keys.filter { before[it] != after[it] }.toSet()
        settings = to
        return PlaceHistory(id, actorId, before.filterKeys { it in changed }, after.filterKeys { it in changed }, now)
    }

    /** 이력에 남길 항목. */
    private fun PlaceSettings.toValues(): Map<String, Any?> = mapOf(
        "status" to status.name,
        "operatingHours" to operatingHours?.let { mapOf("start" to it.start, "end" to it.end) },
        "maxBookingMinutes" to maxBookingMinutes,
        "capacity" to capacity,
        "requiresApproval" to requiresApproval,
    )
}
