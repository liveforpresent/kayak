package kayak.booking.adapter.scheduler

import kayak.booking.application.ExpirePendingBookingsUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** 1분마다 만료를 저장한다. 늦거나 실패해도 새 예약을 막지 않는다(docs/adr/0004_PENDING_EXPIRATION.md). */
@Component
internal class BookingExpirationScheduler(private val expirePendingBookings: ExpirePendingBookingsUseCase) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "\${expire-pending-bookings-cron}")
    fun run() {
        var count = 0
        try {
            while (expirePendingBookings.execute()) count++
        } catch (exception: Exception) {
            log.error("만료 정리를 멈추고 다음 실행 때 다시 한다", exception)
        }
        if (count > 0) log.info("승인 대기 {}건을 만료로 저장했다", count)
    }
}
