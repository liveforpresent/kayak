package kayak.bootstrap.auth

import kayak.member.application.GetCurrentMemberUseCase
import kayak.member.domain.Actor
import kayak.member.domain.Role
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 로그인과 로그아웃은 SecurityConfiguration이 처리한다. */
@RestController
@RequestMapping("/api/auth")
class AuthController(private val getCurrentMemberUseCase: GetCurrentMemberUseCase) {
    @GetMapping("/me")
    fun getCurrentMember(actor: Actor): GetCurrentMemberResponse {
        val result = getCurrentMemberUseCase.execute(actor)
        return GetCurrentMemberResponse(result.id.value, result.name, result.role)
    }
}

data class GetCurrentMemberResponse(val id: Long, val name: String, val role: Role)
