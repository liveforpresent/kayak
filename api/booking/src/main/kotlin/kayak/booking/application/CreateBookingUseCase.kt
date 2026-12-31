package kayak.booking.application

import kayak.booking.application.dto.CreateBookingCommand
import kayak.booking.application.dto.CreateBookingResult
import kayak.booking.application.port.BookingRepository
import kayak.booking.domain.Booking
import kayak.booking.domain.BookingContent
import kayak.booking.domain.BookingId
import kayak.booking.domain.BookingPeriod
import kayak.booking.domain.maxMinutes
import kayak.booking.domain.requireNotInMaintenance
import kayak.common.LimitedConcurrency
import kayak.member.application.MemberLockService
import kayak.place.application.PlaceLockService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit

/** 예약 신청(UC-04). 잠금 순서와 이유는 api/docs/ARCHITECTURE.md 5장과 6장에 있다. */
@Service
internal class CreateBookingUseCase(
    private val memberLock: MemberLockService,
    private val placeLock: PlaceLockService,
    private val bookings: BookingRepository,
    private val clock: Clock,
) {
    @LimitedConcurrency
    @Transactional
    fun execute(command: CreateBookingCommand): CreateBookingResult {
        val content = BookingContent.of(command.title, command.purpose)

        memberLock.lockForBooking(command.bookerId)
        val terms = placeLock.lockForBooking(command.placeId)
        terms.requireNotInMaintenance()
        val period = BookingPeriod(command.startAt, command.endAt)
        val pending = bookings.lockOverlappingPending(command.placeId, command.bookerId, period)

        // 앞선 요청을 기다린 뒤의 시각으로 판단하도록 마지막 잠금 다음에 한 번만 읽는다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS) // DB가 저장하는 정밀도
        bookings.expireStarted(pending, now)

        val others = bookings.findActiveNear(
            command.placeId, command.bookerId, period.startAt, period.endAt, terms.maxMinutes,
        )
        val booking = Booking.create(
            id = BookingId.generate(),
            placeId = command.placeId,
            bookerId = command.bookerId,
            period = period,
            content = content,
            attendeeCount = command.attendeeCount,
            terms = terms,
            others = others,
            now = now,
        )
        return bookings.add(booking).toResult(now)
    }

    private fun Booking.toResult(now: Instant) = CreateBookingResult(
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
