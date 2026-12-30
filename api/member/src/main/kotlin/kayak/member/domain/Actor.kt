package kayak.member.domain

import kayak.common.DomainException

/** 요청을 보낸 로그인한 사용자. 권한과 본인 여부를 판단하는 데 쓴다. */
data class Actor(val id: MemberId, val role: Role) {
    val isAdmin: Boolean get() = role == Role.ADMIN

    /** 관리자 기능의 역할 확인(api/docs/ARCHITECTURE.md 8장). */
    fun requireAdmin() {
        if (!isAdmin) throw DomainException(MemberErrorCode.ADMIN_REQUIRED, "관리자만 할 수 있습니다.")
    }
}
