package kayak.member.adapter.web

import kayak.member.adapter.web.dto.GetCurrentMemberResponse
import kayak.member.application.GetCurrentMemberUseCase
import kayak.member.domain.Actor
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 로그인과 로그아웃은 SecurityConfiguration이 처리한다. */
@RestController
@RequestMapping("/api/auth")
internal class MemberController(private val getCurrentMemberUseCase: GetCurrentMemberUseCase) {
    @GetMapping("/me")
    fun getCurrentMember(actor: Actor): GetCurrentMemberResponse =
        GetCurrentMemberResponse.from(getCurrentMemberUseCase.execute(actor))
}
