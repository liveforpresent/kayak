package kayak.booking.application

import kayak.booking.application.dto.GetBookingHistoryQuery
import kayak.booking.application.dto.GetBookingHistoryResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.requireCanSeeDetailsOf
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 예약 이력(UC-17). 만료는 저장된 뒤에 나타난다(BR-40). */
@Service
internal class GetBookingHistoryUseCase(private val bookings: BookingQueryRepository) {
    @Transactional(readOnly = true)
    fun execute(query: GetBookingHistoryQuery): GetBookingHistoryResult {
        val bookerId = bookings.findBookerId(query.bookingId) ?: throw bookingNotFound()
        query.actor.requireCanSeeDetailsOf(bookerId)
        return bookings.listHistory(query.bookingId)
    }
}
