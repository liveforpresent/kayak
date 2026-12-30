package kayak.booking.domain

import kayak.common.DomainException
import kayak.common.ErrorCode
import kayak.common.ErrorKind

internal enum class BookingErrorCode(override val kind: ErrorKind) : ErrorCode {
    INVALID_REQUEST(ErrorKind.INVALID),
    QUERY_LIMIT_EXCEEDED(ErrorKind.INVALID),
    ADMIN_REQUIRED(ErrorKind.FORBIDDEN),
    NOT_BOOKER(ErrorKind.FORBIDDEN),
    OWN_BOOKING_NOT_ALLOWED(ErrorKind.FORBIDDEN),
    BOOKING_NOT_FOUND(ErrorKind.NOT_FOUND),
    PLACE_TIME_OVERLAP(ErrorKind.CONFLICT),
    BOOKER_TIME_OVERLAP(ErrorKind.CONFLICT),
    VERSION_MISMATCH(ErrorKind.CONFLICT),
    INVALID_BOOKING_STATUS(ErrorKind.CONFLICT),
    REAPPROVAL_NOT_CONFIRMED(ErrorKind.CONFLICT),
    INVALID_BOOKING_TIME(ErrorKind.RULE_VIOLATION),
    START_TIME_PASSED(ErrorKind.RULE_VIOLATION),
    BOOKING_WINDOW_EXCEEDED(ErrorKind.RULE_VIOLATION),
    OUTSIDE_OPERATING_HOURS(ErrorKind.RULE_VIOLATION),
    MAX_DURATION_EXCEEDED(ErrorKind.RULE_VIOLATION),
    CONSECUTIVE_DURATION_EXCEEDED(ErrorKind.RULE_VIOLATION),
    ATTENDEE_COUNT_OUT_OF_RANGE(ErrorKind.RULE_VIOLATION),
    PLACE_IN_MAINTENANCE(ErrorKind.RULE_VIOLATION),
    END_TIME_UNCHANGED(ErrorKind.RULE_VIOLATION),
    INVALID_SEARCH_PERIOD(ErrorKind.RULE_VIOLATION),
}

internal fun requireRule(satisfied: Boolean, code: BookingErrorCode, message: () -> String) {
    if (!satisfied) throw DomainException(code, message())
}
