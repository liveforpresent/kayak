package kayak.member.application

import kayak.member.application.dto.AddInitialMembersCommand
import kayak.member.application.port.MemberRepository
import kayak.member.domain.Member
import kayak.member.domain.MemberId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 없는 초기 계정만 추가한다(UC-22). */
@Service
internal class AddInitialMembersUseCase(private val members: MemberRepository) {
    @Transactional
    fun execute(command: AddInitialMembersCommand) {
        command.members
            .filter { members.findByLoginId(it.loginId) == null }
            .forEach { members.add(Member(MemberId.generate(), it.loginId, it.name, it.role, it.passwordHash)) }
    }
}
