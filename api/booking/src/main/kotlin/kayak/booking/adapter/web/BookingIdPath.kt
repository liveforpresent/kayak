package kayak.booking.adapter.web

import kayak.booking.domain.BookingErrorCode
import kayak.booking.domain.BookingId
import kayak.common.DomainException
import kotlin.uuid.Uuid

/** 경로의 예약 ID를 읽는다. `01a2c306-83c2-75cf-a8a8-238a8a2b560b` 형식이 아니면 거절한다. */
internal fun bookingIdOf(text: String): BookingId = try {
    BookingId(Uuid.parseHexDash(text))
} catch (_: IllegalArgumentException) {
    throw DomainException(BookingErrorCode.INVALID_REQUEST, "예약 ID의 형식이 틀렸습니다.")
}
