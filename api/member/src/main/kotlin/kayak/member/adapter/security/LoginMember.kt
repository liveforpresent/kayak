package kayak.member.adapter.security

import kayak.member.application.port.MemberRepository
import kayak.member.domain.Actor
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Service

/** 세션에 보관하는 로그인 정보. 역할은 유스케이스에서 확인하므로 Spring Security의 권한으로 옮기지 않는다. */
internal class LoginMember(val actor: Actor, loginId: String, passwordHash: String) : User(loginId, passwordHash, emptyList())

/** 로그인은 Spring Security가 처리해 유스케이스가 없으므로 포트로 직접 조회한다(docs/adr/0005_AUTHENTICATION.md). */
@Service
internal class LoginMemberService(private val members: MemberRepository) : UserDetailsService {
    override fun loadUserByUsername(username: String): UserDetails {
        val member = members.findByLoginId(username) ?: throw UsernameNotFoundException("없는 로그인 ID")
        return LoginMember(Actor(member.id, member.role), member.loginId, member.passwordHash)
    }
}
