package kayak.member.application.port

import kayak.member.domain.Member
import kayak.member.domain.MemberId

internal interface MemberRepository {
    fun nextId(): MemberId

    fun add(member: Member)

    fun findById(id: MemberId): Member?

    /** 다른 트랜잭션이 이 계정을 바꾸거나 잠그지 못하게 잠근다. 없는 계정이면 false다. */
    fun lockById(id: MemberId): Boolean

    fun findByLoginId(loginId: String): Member?
}
