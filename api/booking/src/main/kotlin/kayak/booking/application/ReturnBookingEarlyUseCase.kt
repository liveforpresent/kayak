package kayak.booking.application

import kayak.booking.application.dto.ReturnBookingEarlyCommand
import kayak.booking.application.dto.ReturnBookingEarlyResult
import kayak.booking.application.port.BookingRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 조기 반납(UC-07). 시간대를 비울 뿐이라 장소를 잠그지 않는다. */
@Service
internal class ReturnBookingEarlyUseCase(private val bookings: BookingRepository, private val clock: Clock) {
    @Transactional
    fun execute(command: ReturnBookingEarlyCommand): ReturnBookingEarlyResult {
        val booking = bookings.lockById(command.bookingId) ?: throw bookingNotFound()
        // 앞선 요청을 기다린 뒤의 시각으로 판단하도록 마지막 잠금 다음에 한 번만 읽는다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS) // DB가 저장하는 정밀도

        val history = booking.returnEarly(command.actor, now)
        val saved = bookings.update(booking, history)
        return ReturnBookingEarlyResult(saved.id, saved.displayStatus(now), saved.period.endAt, checkNotNull(saved.version))
    }
}
