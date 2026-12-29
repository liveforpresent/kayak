package kayak.member.domain

/** 계정. 앱에서 역할을 바꾸지 않는다(BR-01). 다른 모듈은 [kayak.member.application.MemberService]로만 만든다. */
class Member internal constructor(
    val id: MemberId,
    val loginId: String,
    val name: String,
    val role: Role,
    val passwordHash: String,
)
