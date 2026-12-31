package kayak.booking.application

import kayak.booking.application.dto.ChangeBookingCommand
import kayak.booking.application.dto.ChangeBookingResult
import kayak.booking.application.port.BookingRepository
import kayak.booking.application.port.isStill
import kayak.booking.domain.Booking
import kayak.booking.domain.BookingChange
import kayak.booking.domain.BookingContent
import kayak.booking.domain.maxMinutes
import kayak.booking.domain.requireSameVersion
import kayak.common.LimitedConcurrency
import kayak.member.application.MemberLockService
import kayak.place.application.PlaceLockService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit

/** 예약 변경(UC-05). 잠금 순서와 이유는 api/docs/ARCHITECTURE.md 5장과 6장에 있다. */
@Service
internal class ChangeBookingUseCase(
    private val memberLock: MemberLockService,
    private val placeLock: PlaceLockService,
    private val bookings: BookingRepository,
    private val clock: Clock,
) {
    @LimitedConcurrency
    @Transactional
    fun execute(command: ChangeBookingCommand): ChangeBookingResult {
        val content = BookingContent.of(command.title, command.purpose)
        val change = BookingChange(command.placeId, command.startAt, command.endAt, content, command.attendeeCount)

        val target = bookings.findLockTarget(command.bookingId) ?: throw bookingNotFound()
        memberLock.lockForBooking(target.bookerId)
        val terms = placeLock.lockForBooking(change.placeId)
        val locked = bookings.lockWithOverlappingPending(
            command.bookingId, change.placeId, target.bookerId, change.startAt, change.endAt,
        )
        val booking = locked.find { it.id == command.bookingId } ?: throw bookingNotFound()
        // 앞선 요청을 기다린 뒤의 시각으로 판단하도록 마지막 잠금 다음에 한 번만 읽는다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS) // DB가 저장하는 정밀도

        booking.requireBooker(command.actor)
        requireSameVersion(booking.isStill(target) && booking.version == command.expectedVersion)
        val others = bookings.findActiveNear(
            change.placeId, target.bookerId, change.startAt, change.endAt, terms.maxMinutes,
        )
        val history = booking.change(command.actor, change, terms, others, command.reapprovalConfirmed, now)
            ?: return booking.toResult(now)

        bookings.expireStarted(locked - booking, now)
        return bookings.update(booking, history).toResult(now)
    }

    private fun Booking.toResult(now: Instant) = ChangeBookingResult(
        id = id,
        placeId = placeId,
        startAt = period.startAt,
        endAt = period.endAt,
        title = content.title,
        purpose = content.purpose,
        attendeeCount = attendeeCount,
        status = displayStatus(now),
        createdAt = createdAt,
        version = checkNotNull(version),
    )
}
