package kayak.member.application

import kayak.member.application.dto.GetCurrentMemberResult
import kayak.member.application.port.MemberRepository
import kayak.member.domain.Actor
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 로그인한 사용자를 확인한다(UC-03). */
@Service
internal class GetCurrentMemberUseCase(private val members: MemberRepository) {
    @Transactional(readOnly = true)
    fun execute(actor: Actor): GetCurrentMemberResult {
        val member = checkNotNull(members.findById(actor.id)) { "로그인한 계정이 없다: ${actor.id}" }
        return GetCurrentMemberResult(member.id, member.name, member.role)
    }
}
