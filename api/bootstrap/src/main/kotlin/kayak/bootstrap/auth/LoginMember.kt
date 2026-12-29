package kayak.bootstrap.auth

import kayak.member.application.MemberService
import kayak.member.domain.Actor
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Service

/** 세션에 보관하는 로그인 정보. 역할은 유스케이스에서 확인하므로 Spring Security의 권한으로 옮기지 않는다. */
class LoginMember(val actor: Actor, loginId: String, passwordHash: String) : User(loginId, passwordHash, emptyList())

@Service
class LoginMemberService(private val members: MemberService) : UserDetailsService {
    override fun loadUserByUsername(username: String): UserDetails {
        val member = members.findByLoginId(username) ?: throw UsernameNotFoundException("없는 로그인 ID")
        return LoginMember(Actor(member.id, member.role), member.loginId, member.passwordHash)
    }
}
