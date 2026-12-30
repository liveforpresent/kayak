package kayak.booking.application

import kayak.booking.application.dto.CancelBookingByAdminCommand
import kayak.booking.application.dto.CancelBookingByAdminResult
import kayak.booking.application.port.BookingRepository
import kayak.booking.domain.ProcessingReason
import kayak.booking.domain.requireAdmin
import kayak.booking.domain.requireSameVersion
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 관리자 취소(UC-10). 시간대를 비울 뿐이라 장소를 잠그지 않는다. */
@Service
internal class CancelBookingByAdminUseCase(private val bookings: BookingRepository, private val clock: Clock) {
    @Transactional
    fun execute(command: CancelBookingByAdminCommand): CancelBookingByAdminResult {
        val reason = ProcessingReason.of(command.reason)
        command.actor.requireAdmin()

        val booking = bookings.lockById(command.bookingId) ?: throw bookingNotFound()
        // 앞선 요청을 기다린 뒤의 시각으로 판단하도록 마지막 잠금 다음에 한 번만 읽는다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS) // DB가 저장하는 정밀도

        booking.requireBookedByOther(command.actor)
        requireSameVersion(booking.version == command.expectedVersion)
        val history = booking.cancelByAdmin(command.actor, reason, now)
        val saved = bookings.update(booking, history)
        return CancelBookingByAdminResult(saved.id, saved.displayStatus(now), checkNotNull(saved.version))
    }
}
