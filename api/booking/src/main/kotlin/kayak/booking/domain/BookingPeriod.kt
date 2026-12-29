package kayak.booking.domain

import java.time.Duration
import java.time.Instant

/** 예약 시간. [endAt]은 포함하지 않는다(BR-12). */
internal data class BookingPeriod(val startAt: Instant, val endAt: Instant) {
    val minutes: Long get() = Duration.between(startAt, endAt).toMinutes()

    init {
        // 두 시각이 모두 30분 경계에 있으므로 종료가 시작보다 늦으면 최소 30분이다.
        requireRule(startAt.isOnBoundary() && endAt.isOnBoundary() && startAt < endAt, BookingErrorCode.INVALID_BOOKING_TIME) {
            "예약은 매시 정각이나 30분에 시작하고 끝나야 하며 30분 이상이어야 합니다."
        }
    }

    fun overlaps(other: BookingPeriod): Boolean = startAt < other.endAt && other.startAt < endAt
}

internal const val SLOT_MINUTES = 30L

/** 한국은 UTC와 9시간 차이라 한국 시각의 30분 경계가 UTC에서도 30분 경계다. */
private fun Instant.isOnBoundary(): Boolean = nano == 0 && epochSecond % (SLOT_MINUTES * 60) == 0L
