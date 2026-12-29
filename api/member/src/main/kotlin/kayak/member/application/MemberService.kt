package kayak.member.application

import kayak.member.application.port.MemberRepository
import kayak.member.domain.Member
import kayak.member.domain.Role
import org.springframework.stereotype.Service

/** bootstrap이 맡는 로그인과 초기 계정에만 쓴다. 다른 기능은 유스케이스로 만든다. */
@Service
class MemberService(private val members: MemberRepository) {
    /** 호출하는 쪽의 트랜잭션 안에서만 쓸 수 있다. */
    fun add(loginId: String, name: String, role: Role, passwordHash: String) {
        members.add(Member(members.nextId(), loginId, name, role, passwordHash))
    }

    fun findByLoginId(loginId: String): Member? = members.findByLoginId(loginId)
}
