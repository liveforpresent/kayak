package kayak.member.domain

/** 요청을 보낸 로그인한 사용자. 권한과 본인 여부를 판단하는 데 쓴다. */
data class Actor(val id: MemberId, val role: Role)
