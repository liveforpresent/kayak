package kayak.bootstrap.auth

import kayak.member.application.MemberService
import kayak.member.domain.Role
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate

/**
 * 시작할 때 없는 초기 계정만 추가한다(UC-22, docs/adr/0006_SECRETS_AND_ACCOUNTS.md).
 * 웹 서버가 요청을 받기 전에 끝나야 하므로 ApplicationRunner를 쓰지 않는다. 실패하면 api가 시작되지 않는다.
 */
@Component
class InitialMembers(
    private val members: MemberService,
    private val passwordEncoder: PasswordEncoder,
    private val transaction: TransactionTemplate,
    @Value("\${account-password:}") private val password: String,
) : SmartInitializingSingleton {
    override fun afterSingletonsInstantiated() {
        check(password.isNotBlank()) { "초기 계정의 비밀번호(account-password)가 없어 시작할 수 없습니다." }
        transaction.executeWithoutResult {
            ACCOUNTS.filter { members.findByLoginId(it.loginId) == null }
                .forEach { members.add(it.loginId, it.name, it.role, encode(password)) }
        }
    }

    private fun encode(password: String): String = checkNotNull(passwordEncoder.encode(password))

    private data class Account(val loginId: String, val name: String, val role: Role)

    private companion object {
        // 관리자의 예약은 다른 관리자가 승인해야 하므로 관리자를 2명 둔다(BR-01, BR-24).
        val ACCOUNTS = listOf(
            Account("admin1", "관리자1", Role.ADMIN),
            Account("admin2", "관리자2", Role.ADMIN),
            Account("member1", "구성원1", Role.MEMBER),
            Account("member2", "구성원2", Role.MEMBER),
        )
    }
}
