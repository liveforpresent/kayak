package kayak.place.domain

import kayak.common.DomainException
import kayak.common.ErrorCode
import kayak.common.ErrorKind

internal enum class PlaceErrorCode(override val kind: ErrorKind) : ErrorCode {
    PLACE_NOT_FOUND(ErrorKind.NOT_FOUND),
    VERSION_MISMATCH(ErrorKind.CONFLICT),
    INVALID_PLACE_SETTINGS(ErrorKind.RULE_VIOLATION),
}

internal fun requireValidSetting(valid: Boolean, message: () -> String) {
    if (!valid) throw DomainException(PlaceErrorCode.INVALID_PLACE_SETTINGS, message())
}
