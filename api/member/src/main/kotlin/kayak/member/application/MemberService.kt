package kayak.member.application

import kayak.member.application.port.MemberRepository
import kayak.member.domain.Member
import kayak.member.domain.MemberId
import kayak.member.domain.Role
import org.springframework.stereotype.Service

@Service
class MemberService(private val members: MemberRepository) {
    /** 호출하는 쪽의 트랜잭션 안에서만 쓸 수 있다. */
    fun add(loginId: String, name: String, role: Role, passwordHash: String) {
        members.add(Member(members.nextId(), loginId, name, role, passwordHash))
    }

    fun findById(id: MemberId): Member? = members.findById(id)

    fun findByLoginId(loginId: String): Member? = members.findByLoginId(loginId)
}
