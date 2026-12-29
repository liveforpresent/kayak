package kayak.member.application.port

import kayak.member.domain.Member
import kayak.member.domain.MemberId

interface MemberRepository {
    fun nextId(): MemberId

    fun add(member: Member)

    fun findById(id: MemberId): Member?

    fun findByLoginId(loginId: String): Member?
}
