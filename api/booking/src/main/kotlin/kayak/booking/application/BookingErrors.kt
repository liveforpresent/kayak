package kayak.booking.application

import kayak.booking.domain.BookingErrorCode
import kayak.common.DomainException

internal fun bookingNotFound() = DomainException(BookingErrorCode.BOOKING_NOT_FOUND, "없는 예약입니다.")
