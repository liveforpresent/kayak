package kayak.booking.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate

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

    /** [now]에 일찍 끝낸 시간. 종료는 가까운 다음 30분 경계이고 시작 후 최소 30분은 유지한다(BR-35). */
    fun endedEarlyAt(now: Instant): BookingPeriod {
        val slotSeconds = SLOT_MINUTES * 60
        // 초 미만을 버린 시각을 올림하므로 경계 정각이면 그 시각이다(BR-10).
        val nextBoundary = Instant.ofEpochSecond(Math.ceilDiv(now.epochSecond, slotSeconds) * slotSeconds)
        val newEndAt = maxOf(nextBoundary, startAt.plusSeconds(slotSeconds))
        requireRule(newEndAt < endAt, BookingErrorCode.END_TIME_UNCHANGED) { "지금 끝내도 종료 시각이 달라지지 않습니다." }
        return copy(endAt = newEndAt)
    }

    companion object {
        /** 빈 장소를 찾을 시간대. 종료가 시작보다 빠르면 예약 시간의 단위보다 먼저 알린다(BR-05). */
        fun forSearch(startAt: Instant, endAt: Instant): BookingPeriod {
            requireRule(startAt <= endAt, BookingErrorCode.INVALID_SEARCH_PERIOD) { "종료가 시작보다 빠릅니다." }
            return BookingPeriod(startAt, endAt)
        }

        /** 한국 날짜 [date]의 30분 경계마다 시작하는 [minutes]분을 빠른 순으로 만든다(BR-48). */
        fun allStartingOn(date: LocalDate, minutes: Int): List<BookingPeriod> {
            val nextDay = date.plusDays(1).atStartOfDay(KOREA).toInstant()
            return generateSequence(date.atStartOfDay(KOREA).toInstant()) { it.plusSeconds(SLOT_MINUTES * 60) }
                .takeWhile { it < nextDay }
                .map { BookingPeriod(it, it.plusSeconds(minutes * 60L)) }
                .toList()
        }
    }
}

internal const val SLOT_MINUTES = 30L

/** 한국은 UTC와 9시간 차이라 한국 시각의 30분 경계가 UTC에서도 30분 경계다. */
private fun Instant.isOnBoundary(): Boolean = nano == 0 && epochSecond % (SLOT_MINUTES * 60) == 0L
