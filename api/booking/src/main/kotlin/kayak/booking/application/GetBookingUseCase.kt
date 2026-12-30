package kayak.booking.application

import kayak.booking.application.dto.GetBookingQuery
import kayak.booking.application.dto.GetBookingResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.requireCanSeeDetailsOf
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 예약 상세(UC-16). 시작 시각이 지난 승인 대기는 만료로 보여주기만 하고 저장하지 않는다(BR-27). */
@Service
internal class GetBookingUseCase(private val bookings: BookingQueryRepository, private val clock: Clock) {
    @Transactional(readOnly = true)
    fun execute(query: GetBookingQuery): GetBookingResult {
        val bookerId = bookings.findBookerId(query.bookingId) ?: throw bookingNotFound()
        query.actor.requireCanSeeDetailsOf(bookerId)
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        return bookings.getDetail(query.bookingId, query.actor.id, now)
    }
}
