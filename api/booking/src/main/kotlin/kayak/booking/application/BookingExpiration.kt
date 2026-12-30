package kayak.booking.application

import kayak.booking.application.port.BookingRepository
import kayak.booking.domain.Booking
import java.time.Instant

/**
 * 잠근 [pending] 가운데 시작 시각이 지난 예약을 만료로 저장한다.
 * 새 시간을 저장하기 전에 불러야 DB의 겹침 제약에 걸리지 않는다(docs/adr/0004_PENDING_EXPIRATION.md).
 */
internal fun BookingRepository.expireStarted(pending: List<Booking>, now: Instant) {
    for (booking in pending) {
        booking.expireIfStarted(now)?.let { history -> update(booking, history) }
    }
}
