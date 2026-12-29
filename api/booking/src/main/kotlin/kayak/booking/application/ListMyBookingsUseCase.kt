package kayak.booking.application

import kayak.booking.application.dto.ListMyBookingsQuery
import kayak.booking.application.dto.ListMyBookingsResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.BookingPage
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 내 예약(UC-15). 시작 시각이 지난 승인 대기는 만료로 보여주기만 하고 저장하지 않는다(BR-27, BR-45, BR-46). */
@Service
internal class ListMyBookingsUseCase(private val bookings: BookingQueryRepository, private val clock: Clock) {
    @Transactional(readOnly = true)
    fun execute(query: ListMyBookingsQuery): ListMyBookingsResult {
        val page = BookingPage(query.page, query.size)
        // 초 미만을 버리지 않으면 DB로 보낼 때 반올림되어 종료 시각이 지난 것으로 볼 수 있다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        return bookings.listByBooker(query.bookerId, query.period, page, now)
    }
}
