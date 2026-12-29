package kayak.member.adapter.startup

import kayak.member.application.AddInitialMembersUseCase
import kayak.member.application.port.MemberRepository
import kayak.member.domain.Member
import kayak.member.domain.MemberId
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.security.crypto.factory.PasswordEncoderFactories

class InitialMembersTest {
    @Test
    fun `비밀번호가 없으면 시작하지 않는다`() {
        val useCase = AddInitialMembersUseCase(UnusedMemberRepository)
        val passwordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder()

        assertThrows(IllegalStateException::class.java) {
            InitialMembers(useCase, passwordEncoder, "").afterSingletonsInstantiated()
        }
    }

    /** 부르면 IllegalStateException이 아닌 NotImplementedError로 실패한다. */
    private object UnusedMemberRepository : MemberRepository {
        override fun nextId(): MemberId = TODO()

        override fun add(member: Member) = TODO()

        override fun findById(id: MemberId): Member? = TODO()

        override fun lockById(id: MemberId): Boolean = TODO()

        override fun findByLoginId(loginId: String): Member? = TODO()
    }
}
