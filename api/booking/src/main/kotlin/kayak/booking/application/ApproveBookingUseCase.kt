package kayak.booking.application

import kayak.booking.application.dto.ApproveBookingCommand
import kayak.booking.application.dto.ApproveBookingResult
import kayak.booking.application.port.BookingLockTarget
import kayak.booking.application.port.BookingRepository
import kayak.booking.domain.Booking
import kayak.booking.domain.requireAdmin
import kayak.booking.domain.requireSameVersion
import kayak.place.application.PlaceLockService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 승인(UC-08). 잠금 순서와 이유는 api/docs/ARCHITECTURE.md 5장과 6장에 있다. */
@Service
internal class ApproveBookingUseCase(
    private val placeLock: PlaceLockService,
    private val bookings: BookingRepository,
    private val clock: Clock,
) {
    @Transactional
    fun execute(command: ApproveBookingCommand): ApproveBookingResult {
        command.actor.requireAdmin()

        val target = bookings.findLockTarget(command.bookingId) ?: throw bookingNotFound()
        val terms = placeLock.lockForBooking(target.placeId)
        val booking = bookings.lockById(command.bookingId) ?: throw bookingNotFound()
        // 앞선 요청을 기다린 뒤의 시각으로 판단하도록 마지막 잠금 다음에 한 번만 읽는다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS) // DB가 저장하는 정밀도

        booking.requireBookedByOther(command.actor)
        requireSameVersion(booking.isStill(target) && booking.version == command.expectedVersion)
        val history = booking.approve(command.actor, terms, now)
        val saved = bookings.update(booking, history)
        return ApproveBookingResult(saved.id, saved.displayStatus(now), checkNotNull(saved.version))
    }

    /** 다르면 잠그지 않은 장소의 예약일 수 있다. */
    private fun Booking.isStill(target: BookingLockTarget) = placeId == target.placeId && version == target.version
}
