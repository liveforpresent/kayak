package kayak.booking.domain

import kayak.member.domain.MemberId
import kayak.place.domain.BookingTerms
import kayak.place.domain.PlaceId
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** 날짜와 시각으로 판단하는 규칙의 시간대. 서버의 기본 시간대를 쓰지 않는다(docs/adr/0007_TIME_STORAGE.md). */
internal val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

private const val DEFAULT_MAX_MINUTES = 8 * 60
private const val MINUTES_OF_DAY = 24 * 60
private const val WINDOW_DAYS = 30L
private const val APPROVAL_WINDOW_DAYS = 90L

/** 점검 중인 장소는 날짜와 관계없이 새로 예약하거나 승인할 수 없다(BR-37). */
internal fun BookingTerms.requireNotInMaintenance() =
    requireRule(!inMaintenance, BookingErrorCode.PLACE_IN_MAINTENANCE) { "점검 중인 장소는 예약하거나 승인할 수 없습니다." }

/** 장소의 최대 시간. 정하지 않은 장소는 8시간이다(BR-18, BR-19). */
internal val BookingTerms.maxMinutes: Int get() = maxBookingMinutes ?: DEFAULT_MAX_MINUTES

/** 신청하거나 관리자가 다시 확인해야 하는 내용을 바꾼 예약의 상태(BR-23, BR-30). */
internal val BookingTerms.initialStatus: BookingStatus
    get() = if (requiresApproval) BookingStatus.PENDING else BookingStatus.CONFIRMED

/** 장소 설정, 현재 시각, 다른 예약으로 판단하는 규칙. 시각은 초 미만을 버리고 판단한다(BR-10). */
internal class BookingRules(private val terms: BookingTerms, now: Instant) {
    private val now = now.truncatedTo(ChronoUnit.SECONDS)

    /**
     * 장소 설정과 현재 시각으로만 보면 [period]에 예약할 수 있는지. 빈 장소 검색이 쓴다(BR-05).
     * 정원과 겹침은 검색 조건이 거르고, 예약자의 다른 예약은 신청할 때 검사한다.
     */
    fun allowsPeriod(period: BookingPeriod): Boolean =
        !terms.inMaintenance && startsInTime(period) && isWithinWindow(period) &&
            isWithinOperatingHours(period) && isWithinMaxDuration(period)

    /** 신규 신청의 모든 조건을 검사한다. 여러 개를 어기면 먼저 걸린 이유로 거절한다(api/docs/USE_CASES.md 3장). */
    fun checkNew(
        period: BookingPeriod,
        attendeeCount: Int,
        placeId: PlaceId,
        bookerId: MemberId,
        others: List<Booking>,
    ) {
        checkStart(startsInTime(period))
        checkAfterStart(period, attendeeCount, placeId, bookerId, others)
    }

    /** 장소나 시간을 바꿀 때의 조건을 검사한다. 신규 신청과 달리 즉시 이용이 없다(BR-14, BR-32). */
    fun checkMoved(
        period: BookingPeriod,
        attendeeCount: Int,
        placeId: PlaceId,
        bookerId: MemberId,
        others: List<Booking>,
    ) {
        checkStart(now < period.startAt)
        checkAfterStart(period, attendeeCount, placeId, bookerId, others)
    }

    private fun checkAfterStart(
        period: BookingPeriod,
        attendeeCount: Int,
        placeId: PlaceId,
        bookerId: MemberId,
        others: List<Booking>,
    ) {
        checkWindow(period)
        checkOperatingHours(period)
        checkDuration(period)
        checkAttendeeCount(attendeeCount)

        val active = others.filter { it.occupiesTime(now) }
        // 같은 장소의 본인 예약과 겹친 것을 다른 사람에게 뺏긴 것으로 알리지 않도록 본인 예약을 먼저 본다.
        checkBookerOverlap(period, bookerId, active)
        checkPlaceOverlap(period, placeId, active)
        checkConsecutiveDuration(period, active.filter { it.placeId == placeId && it.bookerId == bookerId })
    }

    /** BR-13, BR-14 */
    private fun startsInTime(period: BookingPeriod): Boolean {
        val inCurrentSlot = now < period.startAt.plus(SLOT_MINUTES, ChronoUnit.MINUTES)
        val immediateUse = !terms.requiresApproval && inCurrentSlot
        return now < period.startAt || immediateUse
    }

    private fun checkStart(inTime: Boolean) =
        requireRule(inTime, BookingErrorCode.START_TIME_PASSED) { "시작 시각이 이미 지났습니다." }

    /** BR-15 */
    private val windowDays = if (terms.requiresApproval) APPROVAL_WINDOW_DAYS else WINDOW_DAYS

    private fun isWithinWindow(period: BookingPeriod): Boolean {
        val lastDate = now.atZone(KOREA).toLocalDate().plusDays(windowDays)
        return period.startAt.atZone(KOREA).toLocalDate() <= lastDate
    }

    private fun checkWindow(period: BookingPeriod) =
        requireRule(isWithinWindow(period), BookingErrorCode.BOOKING_WINDOW_EXCEEDED) {
            "이 장소는 ${windowDays}일 후까지 예약할 수 있습니다."
        }

    /** BR-16, BR-17. 종료도 시작 날짜의 자정부터 세므로 자정을 넘으면 1440보다 커서 운영시간을 벗어난다. */
    private fun isWithinOperatingHours(period: BookingPeriod): Boolean {
        val hours = terms.operatingHours ?: return true
        if (hours.openMinute == 0 && hours.closeMinute == MINUTES_OF_DAY) return true
        val midnight = period.startAt.atZone(KOREA).toLocalDate().atStartOfDay(KOREA).toInstant()
        val startMinute = Duration.between(midnight, period.startAt).toMinutes()
        val endMinute = Duration.between(midnight, period.endAt).toMinutes()
        return startMinute >= hours.openMinute && endMinute <= hours.closeMinute
    }

    private fun checkOperatingHours(period: BookingPeriod) =
        requireRule(isWithinOperatingHours(period), BookingErrorCode.OUTSIDE_OPERATING_HOURS) {
            "운영시간 안에서만 예약할 수 있습니다."
        }

    /** BR-18, BR-19 */
    private fun isWithinMaxDuration(period: BookingPeriod): Boolean = period.minutes <= terms.maxMinutes

    private fun checkDuration(period: BookingPeriod) =
        requireRule(isWithinMaxDuration(period), BookingErrorCode.MAX_DURATION_EXCEEDED) {
            "이 장소는 한 번에 ${terms.maxMinutes}분까지 예약할 수 있습니다."
        }

    /** BR-22 */
    fun checkAttendeeCount(attendeeCount: Int) =
        requireRule(attendeeCount in 1..terms.capacity, BookingErrorCode.ATTENDEE_COUNT_OUT_OF_RANGE) {
            "인원은 1명부터 ${terms.capacity}명까지입니다."
        }

    /** BR-12. 상대 예약의 상태나 내용은 알리지 않는다(BR-04). */
    private fun checkPlaceOverlap(period: BookingPeriod, placeId: PlaceId, active: List<Booking>) =
        requireRule(
            active.none { it.placeId == placeId && it.period.overlaps(period) },
            BookingErrorCode.PLACE_TIME_OVERLAP,
        ) { PLACE_OVERLAP_MESSAGE }

    /** BR-21 */
    private fun checkBookerOverlap(period: BookingPeriod, bookerId: MemberId, active: List<Booking>) =
        requireRule(
            active.none { it.bookerId == bookerId && it.period.overlaps(period) },
            BookingErrorCode.BOOKER_TIME_OVERLAP,
        ) { BOOKER_OVERLAP_MESSAGE }

    /** BR-20. 맞닿은 예약에 또 맞닿은 예약까지 모두 더한다. */
    private fun checkConsecutiveDuration(period: BookingPeriod, own: List<Booking>) {
        var startAt = period.startAt
        var endAt = period.endAt
        for (booking in own.sortedByDescending { it.period.startAt }) {
            if (booking.period.endAt == startAt) startAt = booking.period.startAt
        }
        for (booking in own.sortedBy { it.period.startAt }) {
            if (booking.period.startAt == endAt) endAt = booking.period.endAt
        }
        requireRule(
            Duration.between(startAt, endAt).toMinutes() <= terms.maxMinutes,
            BookingErrorCode.CONSECUTIVE_DURATION_EXCEEDED,
        ) { "이어진 예약을 합쳐 ${terms.maxMinutes}분까지 예약할 수 있습니다." }
    }
}

internal const val PLACE_OVERLAP_MESSAGE = "이미 예약된 시간과 겹칩니다."
internal const val BOOKER_OVERLAP_MESSAGE = "같은 시간에 내 예약이 이미 있습니다. '내 예약'에서 확인해 주세요."
