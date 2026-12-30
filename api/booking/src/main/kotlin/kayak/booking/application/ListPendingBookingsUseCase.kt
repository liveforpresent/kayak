package kayak.booking.application

import kayak.booking.application.dto.ListPendingBookingsQuery
import kayak.booking.application.dto.ListPendingBookingsResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.BookingPage
import kayak.booking.domain.requireAdmin
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 승인 대기 목록(UC-18). 시작 시각이 지난 예약은 저장된 상태와 관계없이 뺀다(BR-27, BR-28, BR-46). */
@Service
internal class ListPendingBookingsUseCase(private val bookings: BookingQueryRepository, private val clock: Clock) {
    @Transactional(readOnly = true)
    fun execute(query: ListPendingBookingsQuery): ListPendingBookingsResult {
        val page = BookingPage(query.page, query.size)
        query.actor.requireAdmin()
        // 초 미만을 버리지 않으면 DB로 보낼 때 반올림되어 시작 시각이 지난 것으로 볼 수 있다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        return bookings.listPending(query.actor.id, page, now)
    }
}
