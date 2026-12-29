package kayak.booking.domain

import kayak.member.domain.Actor
import kayak.member.domain.MemberId
import kayak.member.domain.Role

internal val Actor.isAdmin: Boolean get() = role == Role.ADMIN

/** 예약의 전체 내용은 예약자와 관리자만 본다(BR-04). */
internal fun Actor.canSeeDetailsOf(bookerId: MemberId): Boolean = isAdmin || id == bookerId

internal fun Actor.requireAdmin() =
    requireRule(isAdmin, BookingErrorCode.ADMIN_REQUIRED) { "관리자만 할 수 있습니다." }
