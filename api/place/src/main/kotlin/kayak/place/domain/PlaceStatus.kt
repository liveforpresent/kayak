package kayak.place.domain

import kayak.common.DomainException

internal enum class PlaceStatus {
    ACTIVE,
    MAINTENANCE,
    ;

    companion object {
        fun of(value: String): PlaceStatus = entries.find { it.name == value }
            ?: throw DomainException(PlaceErrorCode.INVALID_PLACE_SETTINGS, "모르는 상태입니다: $value")
    }
}
