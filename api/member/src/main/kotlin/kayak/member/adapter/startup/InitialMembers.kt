package kayak.member.adapter.startup

import kayak.member.application.AddInitialMembersUseCase
import kayak.member.application.dto.AddInitialMembersCommand
import kayak.member.application.dto.AddInitialMembersCommand.InitialMember
import kayak.member.domain.Role
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

/**
 * 시작할 때 초기 계정을 추가한다(docs/adr/0006_SECRETS_AND_ACCOUNTS.md).
 * 웹 서버가 요청을 받기 전에 끝나야 하므로 ApplicationRunner를 쓰지 않는다. 실패하면 api가 시작되지 않는다.
 */
@Component
internal class InitialMembers(
    private val addInitialMembersUseCase: AddInitialMembersUseCase,
    private val passwordEncoder: PasswordEncoder,
    @Value("\${account-password:}") private val password: String,
) : SmartInitializingSingleton {
    override fun afterSingletonsInstantiated() {
        check(password.isNotBlank()) { "초기 계정의 비밀번호(account-password)가 없어 시작할 수 없습니다." }
        // 관리자의 예약은 다른 관리자가 승인해야 하므로 관리자를 2명 둔다(BR-01, BR-24).
        val members = listOf(
            InitialMember("admin1", "관리자1", Role.ADMIN, hashPassword()),
            InitialMember("admin2", "관리자2", Role.ADMIN, hashPassword()),
            InitialMember("member1", "구성원1", Role.MEMBER, hashPassword()),
            InitialMember("member2", "구성원2", Role.MEMBER, hashPassword()),
        )
        addInitialMembersUseCase.execute(AddInitialMembersCommand(members))
    }

    /** 부를 때마다 솔트가 달라 계정마다 해시가 다르다. */
    private fun hashPassword(): String = checkNotNull(passwordEncoder.encode(password))
}
