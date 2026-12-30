package kayak.booking.application

import kayak.booking.application.port.BookingRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 승인 대기 만료 정리(UC-24). 한 트랜잭션에서 한 건만 저장한다(docs/adr/0004_PENDING_EXPIRATION.md). */
@Service
internal class ExpirePendingBookingsUseCase(private val bookings: BookingRepository, private val clock: Clock) {
    /** 만료를 저장했으면 true, 남은 대상이 없으면 false를 돌려준다. */
    @Transactional
    fun execute(): Boolean {
        // 잠긴 예약을 기다리지 않고 건너뛰므로 잠그기 전에 읽어도 시각이 늦어지지 않는다.
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        val booking = bookings.lockNextStartedPending(now) ?: return false
        val history = booking.expireIfStarted(now) ?: return false
        bookings.update(booking, history)
        return true
    }
}
