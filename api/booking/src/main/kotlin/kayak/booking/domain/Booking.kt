package kayak.booking.domain

import kayak.member.domain.Actor
import kayak.member.domain.MemberId
import kayak.place.domain.BookingTerms
import kayak.place.domain.PlaceId
import java.time.Instant

/** 한 사람이 한 장소를 정해진 시간 동안 쓰겠다고 신청한 것. [version]은 아직 저장하지 않았으면 null이다. */
internal class Booking private constructor(
    val id: BookingId,
    val placeId: PlaceId,
    val bookerId: MemberId,
    val period: BookingPeriod,
    val originalEndAt: Instant,
    val content: BookingContent,
    val attendeeCount: Int,
    status: BookingStatus,
    val createdAt: Instant,
    val version: Long?,
) {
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
        status = BookingStatus.EXPIRED
        return pendingHistory(actor = null, BookingAction.EXPIRE, reason = null, occurredAt = period.startAt)
    }

    /** 관리자는 본인 예약을 관리자로서 처리할 수 없다(BR-24, BR-26). */
    fun requireBookedByOther(actor: Actor) =
        requireRule(actor.id != bookerId, BookingErrorCode.OWN_BOOKING_NOT_ALLOWED) {
            "본인의 예약은 승인하거나 거절할 수 없습니다."
        }

    /** 신청한 뒤 바뀐 장소 설정은 점검 여부만 확인한다(BR-09, BR-25, BR-37). */
    fun approve(actor: Actor, terms: BookingTerms, now: Instant): BookingHistory {
        requireBookedByOther(actor)
        requirePending(now)
        terms.requireNotInMaintenance()
        status = BookingStatus.CONFIRMED
        return pendingHistory(actor, BookingAction.APPROVE, reason = null, occurredAt = now)
    }

    /** BR-26 */
    fun reject(actor: Actor, reason: ProcessingReason, now: Instant): BookingHistory {
        requireBookedByOther(actor)
        requirePending(now)
        status = BookingStatus.REJECTED
        return pendingHistory(actor, BookingAction.REJECT, reason, occurredAt = now)
    }

    /** 시작 시각이 지났으면 만료된 것으로 본다(BR-27). */
    private fun requirePending(now: Instant) =
        requireRule(displayStatus(now) == BookingDisplayStatus.PENDING, BookingErrorCode.INVALID_BOOKING_STATUS) {
            "승인 대기인 예약만 처리할 수 있습니다."
        }

    /** 승인 대기에서 지금 상태로 바뀐 이력. */
    private fun pendingHistory(actor: Actor?, action: BookingAction, reason: ProcessingReason?, occurredAt: Instant) =
        BookingHistory(
            bookingId = id,
            actorId = actor?.id,
            action = action,
            reason = reason?.text,
            before = mapOf("status" to BookingStatus.PENDING.name),
            after = mapOf("status" to status.name),
            occurredAt = occurredAt,
        )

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
            val status = if (terms.requiresApproval) BookingStatus.PENDING else BookingStatus.CONFIRMED
            return Booking(id, placeId, bookerId, period, period.endAt, content, attendeeCount, status, now, null)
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
