package kayak.member.domain

/** 계정. 앱에서 역할을 바꾸지 않는다(BR-01). 비밀번호 해시가 있어 다른 모듈에 공개하지 않는다. */
internal class Member(
    val id: MemberId,
    val loginId: String,
    val name: String,
    val role: Role,
    val passwordHash: String,
)
