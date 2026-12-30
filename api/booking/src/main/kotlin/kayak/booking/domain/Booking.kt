package kayak.booking.domain

import kayak.member.domain.Actor
import kayak.member.domain.MemberId
import kayak.place.domain.BookingTerms
import kayak.place.domain.PlaceId
import java.time.Instant

/** 한 사람이 한 장소를 정해진 시간 동안 쓰겠다고 신청한 것. [version]은 아직 저장하지 않았으면 null이다. */
internal class Booking private constructor(
    val id: BookingId,
    placeId: PlaceId,
    val bookerId: MemberId,
    period: BookingPeriod,
    originalEndAt: Instant,
    content: BookingContent,
    attendeeCount: Int,
    status: BookingStatus,
    val createdAt: Instant,
    val version: Long?,
) {
    var placeId: PlaceId = placeId
        private set

    var period: BookingPeriod = period
        private set

    var originalEndAt: Instant = originalEndAt
        private set

    var content: BookingContent = content
        private set

    var attendeeCount: Int = attendeeCount
        private set

    var status: BookingStatus = status
        private set

    fun displayStatus(now: Instant): BookingDisplayStatus = status.displayAt(now, period.startAt, period.endAt)

    /** 다른 예약의 겹침과 합산 검사에 포함되는지(BR-12, BR-20, BR-21, BR-27). 이미 끝난 확정 예약도 포함한다. */
    fun occupiesTime(now: Instant): Boolean = when (displayStatus(now)) {
        BookingDisplayStatus.PENDING,
        BookingDisplayStatus.CONFIRMED,
        BookingDisplayStatus.IN_USE,
        BookingDisplayStatus.ENDED,
        -> true
        BookingDisplayStatus.REJECTED,
        BookingDisplayStatus.CANCELLED,
        BookingDisplayStatus.EXPIRED,
        -> false
    }

    /** 시작 시각이 지난 승인 대기를 만료로 바꾸고 이력을 돌려준다. 바꿀 것이 없으면 null이다(BR-27, BR-40). */
    fun expireIfStarted(now: Instant): BookingHistory? {
        if (status != BookingStatus.PENDING || displayStatus(now) != BookingDisplayStatus.EXPIRED) return null
        return changeStatus(BookingStatus.EXPIRED, BookingAction.EXPIRE, actor = null, reason = null, period.startAt)
    }

    /** 타인에게는 예약의 상태를 드러내지 않도록 가장 먼저 확인한다(BR-43). */
    fun requireBooker(actor: Actor) =
        requireRule(actor.id == bookerId, BookingErrorCode.NOT_BOOKER) { "예약자만 할 수 있습니다." }

    /** 관리자는 본인 예약을 관리자로서 처리할 수 없다(BR-24, BR-26, BR-36). */
    fun requireBookedByOther(actor: Actor) =
        requireRule(actor.id != bookerId, BookingErrorCode.OWN_BOOKING_NOT_ALLOWED) {
            "본인의 예약은 관리자로서 처리할 수 없습니다."
        }

    /** 신청한 뒤 바뀐 장소 설정은 점검 여부만 확인한다(BR-09, BR-25, BR-37). */
    fun approve(actor: Actor, terms: BookingTerms, now: Instant): BookingHistory {
        requireBookedByOther(actor)
        requireStatus(now, BookingDisplayStatus.PENDING) { "승인 대기인 예약만 승인할 수 있습니다." }
        terms.requireNotInMaintenance()
        return changeStatus(BookingStatus.CONFIRMED, BookingAction.APPROVE, actor, reason = null, now)
    }

    /** BR-26 */
    fun reject(actor: Actor, reason: ProcessingReason, now: Instant): BookingHistory {
        requireBookedByOther(actor)
        requireStatus(now, BookingDisplayStatus.PENDING) { "승인 대기인 예약만 거절할 수 있습니다." }
        return changeStatus(BookingStatus.REJECTED, BookingAction.REJECT, actor, reason, now)
    }

    /**
     * 예약자의 변경(BR-29~BR-33, BR-38). [terms]는 변경 후 장소의 설정이고, 바뀐 항목에 필요한 규칙만 검사한다.
     * [others]는 신청할 때와 같고 이 예약이 들어 있어도 된다. 값이 모두 같으면 바꾸지 않고 null을 돌려준다.
     */
    fun change(
        actor: Actor,
        to: BookingChange,
        terms: BookingTerms,
        others: List<Booking>,
        reapprovalConfirmed: Boolean,
        now: Instant,
    ): BookingHistory? {
        requireBooker(actor)
        requireStatus(now, BookingDisplayStatus.PENDING, BookingDisplayStatus.CONFIRMED) {
            "시작 전의 승인 대기나 확정 예약만 바꿀 수 있습니다."
        }
        val moved = to.placeId != placeId || to.startAt != period.startAt || to.endAt != period.endAt
        val attendeeCountChanged = to.attendeeCount != attendeeCount
        val needsReview = moved || attendeeCountChanged || to.content.purpose != content.purpose
        if (!needsReview && to.content.title == content.title) return null

        if (needsReview) {
            requireRule(!terms.inMaintenance, BookingErrorCode.PLACE_IN_MAINTENANCE) {
                "점검 중인 장소의 예약은 제목만 바꾸거나 다른 장소로 옮길 수 있습니다."
            }
        }
        val newPeriod = if (moved) BookingPeriod(to.startAt, to.endAt) else period
        val rules = BookingRules(terms, now)
        if (moved) {
            rules.checkMoved(newPeriod, to.attendeeCount, to.placeId, bookerId, others.filter { it.id != id })
        } else if (attendeeCountChanged) {
            rules.checkAttendeeCount(to.attendeeCount)
        }
        val newStatus = if (needsReview) terms.initialStatus else status
        requireRule(
            reapprovalConfirmed || status != BookingStatus.CONFIRMED || newStatus != BookingStatus.PENDING,
            BookingErrorCode.REAPPROVAL_NOT_CONFIRMED,
        ) { "바꾸면 다시 승인받아야 하고, 거절되거나 만료되면 예약이 종료됩니다. 확인한 뒤 다시 요청해 주세요." }

        val before = changeableValues()
        placeId = to.placeId
        if (moved) {
            period = newPeriod
            originalEndAt = newPeriod.endAt
        }
        content = to.content
        attendeeCount = to.attendeeCount
        status = newStatus
        val after = changeableValues()
        val changed = before.keys.filter { before[it] != after[it] }.toSet()
        return BookingHistory(
            id, actor.id, BookingAction.CHANGE, null, before.filterKeys { it in changed }, after.filterKeys { it in changed }, now,
        )
    }

    /** 이력에 남길 항목. */
    private fun changeableValues(): Map<String, Any?> = mapOf(
        "placeId" to placeId.value,
        "startAt" to period.startAt.toString(),
        "endAt" to period.endAt.toString(),
        "title" to content.title,
        "purpose" to content.purpose,
        "attendeeCount" to attendeeCount,
        "status" to status.name,
    )

    /** 예약자의 취소(BR-34). */
    fun cancel(actor: Actor, now: Instant): BookingHistory {
        requireBooker(actor)
        requireStatus(now, BookingDisplayStatus.PENDING, BookingDisplayStatus.CONFIRMED) {
            "시작 전의 승인 대기나 확정 예약만 취소할 수 있습니다."
        }
        return changeStatus(BookingStatus.CANCELLED, BookingAction.CANCEL, actor, reason = null, now)
    }

    /** 관리자의 취소(BR-36). 승인 대기는 거절해야 한다. */
    fun cancelByAdmin(actor: Actor, reason: ProcessingReason, now: Instant): BookingHistory {
        requireBookedByOther(actor)
        requireStatus(now, BookingDisplayStatus.CONFIRMED) { "시작 전의 확정 예약만 취소할 수 있습니다." }
        return changeStatus(BookingStatus.CANCELLED, BookingAction.CANCEL, actor, reason, now)
    }

    /** BR-35 */
    fun returnEarly(actor: Actor, now: Instant): BookingHistory {
        requireBooker(actor)
        requireStatus(now, BookingDisplayStatus.IN_USE) { "이용 중인 예약만 반납할 수 있습니다." }
        return shorten(BookingAction.RETURN_EARLY, actor, reason = null, now)
    }

    /** BR-36 */
    fun endEarly(actor: Actor, reason: ProcessingReason, now: Instant): BookingHistory {
        requireBookedByOther(actor)
        requireStatus(now, BookingDisplayStatus.IN_USE) { "이용 중인 예약만 종료할 수 있습니다." }
        return shorten(BookingAction.END_EARLY, actor, reason, now)
    }

    /** 저장된 상태가 아니라 [now]까지 고려한 상태로 판단한다(BR-27, BR-39). */
    private fun requireStatus(now: Instant, vararg allowed: BookingDisplayStatus, message: () -> String) =
        requireRule(displayStatus(now) in allowed, BookingErrorCode.INVALID_BOOKING_STATUS, message)

    private fun changeStatus(
        newStatus: BookingStatus,
        action: BookingAction,
        actor: Actor?,
        reason: ProcessingReason?,
        occurredAt: Instant,
    ): BookingHistory {
        val before = mapOf("status" to status.name)
        status = newStatus
        return BookingHistory(id, actor?.id, action, reason?.text, before, mapOf("status" to status.name), occurredAt)
    }

    /** 종료 시각만 앞당긴다. [originalEndAt]은 그대로 둔다(BR-45). */
    private fun shorten(action: BookingAction, actor: Actor, reason: ProcessingReason?, now: Instant): BookingHistory {
        val before = mapOf("endAt" to period.endAt.toString())
        period = period.endedEarlyAt(now)
        return BookingHistory(id, actor.id, action, reason?.text, before, mapOf("endAt" to period.endAt.toString()), now)
    }

    companion object {
        /** 신청 규칙을 모두 검사하고 예약을 만든다. [others]는 같은 장소나 같은 예약자의 겹치거나 이어진 예약이다. */
        fun create(
            id: BookingId,
            placeId: PlaceId,
            bookerId: MemberId,
            period: BookingPeriod,
            content: BookingContent,
            attendeeCount: Int,
            terms: BookingTerms,
            others: List<Booking>,
            now: Instant,
        ): Booking {
            BookingRules(terms, now).checkNew(period, attendeeCount, placeId, bookerId, others)
            return Booking(
                id, placeId, bookerId, period, period.endAt, content, attendeeCount, terms.initialStatus, now, null,
            )
        }

        /** 저장된 값을 되살린다. 신청할 때의 규칙은 검사하지 않는다. */
        fun restore(
            id: BookingId,
            placeId: PlaceId,
            bookerId: MemberId,
            period: BookingPeriod,
            originalEndAt: Instant,
            content: BookingContent,
            attendeeCount: Int,
            status: BookingStatus,
            createdAt: Instant,
            version: Long,
        ): Booking =
            Booking(id, placeId, bookerId, period, originalEndAt, content, attendeeCount, status, createdAt, version)
    }
}
