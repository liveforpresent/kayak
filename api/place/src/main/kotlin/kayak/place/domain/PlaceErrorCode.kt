package kayak.place.domain

import kayak.common.DomainException
import kayak.common.ErrorCode
import kayak.common.ErrorKind

internal enum class PlaceErrorCode(override val kind: ErrorKind) : ErrorCode {
    INVALID_PLACE_SETTINGS(ErrorKind.RULE_VIOLATION),
}

internal fun requireValidSetting(valid: Boolean, message: () -> String) {
    if (!valid) throw DomainException(PlaceErrorCode.INVALID_PLACE_SETTINGS, message())
}
