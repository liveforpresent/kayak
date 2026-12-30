package kayak.booking.domain

import kayak.member.domain.Actor
import kayak.member.domain.MemberId
import kayak.member.domain.Role

internal val Actor.isAdmin: Boolean get() = role == Role.ADMIN

/** 예약의 전체 내용은 예약자와 관리자만 본다(BR-04). */
internal fun Actor.canSeeDetailsOf(bookerId: MemberId): Boolean = isAdmin || id == bookerId

/** 처리할 예약이 요청한 사람이 본 뒤로 바뀌지 않았는지(BR-42). 무엇이 바뀌었는지는 알리지 않는다. */
internal fun requireSameVersion(same: Boolean) =
    requireRule(same, BookingErrorCode.VERSION_MISMATCH) { "그 사이 예약이 바뀌었습니다. 다시 확인해 주세요." }

internal fun Actor.requireAdmin() =
    requireRule(isAdmin, BookingErrorCode.ADMIN_REQUIRED) { "관리자만 할 수 있습니다." }
