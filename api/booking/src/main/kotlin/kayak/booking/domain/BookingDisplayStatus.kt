package kayak.booking.domain

import java.time.Instant
import java.time.temporal.ChronoUnit

/** 조회하는 시각까지 고려한 상태(BR-27, BR-39). [IN_USE]와 [ENDED]는 저장하지 않는다. */
internal enum class BookingDisplayStatus {
    PENDING,
    CONFIRMED,
    IN_USE,
    ENDED,
    REJECTED,
    CANCELLED,
    EXPIRED,
}

/** 저장된 상태가 아직 승인 대기여도 시작 시각이 지났으면 만료다. 애그리거트를 거치지 않는 조회도 이 함수로 계산한다. */
internal fun BookingStatus.displayAt(now: Instant, startAt: Instant, endAt: Instant): BookingDisplayStatus {
    val time = now.truncatedTo(ChronoUnit.SECONDS)
    return when (this) {
        BookingStatus.PENDING -> if (time < startAt) BookingDisplayStatus.PENDING else BookingDisplayStatus.EXPIRED
        BookingStatus.CONFIRMED -> when {
            time < startAt -> BookingDisplayStatus.CONFIRMED
            time < endAt -> BookingDisplayStatus.IN_USE
            else -> BookingDisplayStatus.ENDED
        }
        BookingStatus.REJECTED -> BookingDisplayStatus.REJECTED
        BookingStatus.CANCELLED -> BookingDisplayStatus.CANCELLED
        BookingStatus.EXPIRED -> BookingDisplayStatus.EXPIRED
    }
}
