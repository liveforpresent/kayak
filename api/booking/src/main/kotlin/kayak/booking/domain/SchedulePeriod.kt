package kayak.booking.domain

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 장소 일정의 기간. 한국 날짜이며 [endDate]도 포함한다(BR-44). */
internal data class SchedulePeriod(val startDate: LocalDate, val endDate: LocalDate) {
    val startAt: Instant get() = startDate.atStartOfDay(KOREA).toInstant()

    /** 포함하지 않는다. */
    val endAt: Instant get() = endDate.plusDays(1).atStartOfDay(KOREA).toInstant()

    init {
        requireRule(startDate <= endDate, BookingErrorCode.INVALID_SEARCH_PERIOD) { "종료일이 시작일보다 빠릅니다." }
    }

    companion object {
        private const val MAX_DAYS = 31L

        /** 권한과 장소보다 먼저 알릴 입력 오류를 검사한다(api/docs/USE_CASES.md 3장). */
        fun requireValidInput(startDate: LocalDate?, endDate: LocalDate?) {
            requireRule((startDate == null) == (endDate == null), BookingErrorCode.INVALID_REQUEST) {
                "시작일과 종료일은 함께 보내야 합니다."
            }
            if (startDate == null || endDate == null) return
            requireRule(ChronoUnit.DAYS.between(startDate, endDate) < MAX_DAYS, BookingErrorCode.QUERY_LIMIT_EXCEEDED) {
                "일정은 한 번에 ${MAX_DAYS}일까지 조회할 수 있습니다."
            }
        }

        /** 둘 다 생략하면 오늘 하루다. */
        fun of(startDate: LocalDate?, endDate: LocalDate?, now: Instant): SchedulePeriod {
            requireValidInput(startDate, endDate)
            val today = now.atZone(KOREA).toLocalDate()
            return SchedulePeriod(startDate ?: today, endDate ?: today)
        }
    }
}
