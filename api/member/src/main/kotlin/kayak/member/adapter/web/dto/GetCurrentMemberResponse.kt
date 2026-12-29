package kayak.member.adapter.web.dto

import kayak.member.application.dto.GetCurrentMemberResult
import kayak.member.domain.Role

internal data class GetCurrentMemberResponse(val id: Long, val name: String, val role: Role) {
    companion object {
        fun from(result: GetCurrentMemberResult): GetCurrentMemberResponse =
            GetCurrentMemberResponse(result.id.value, result.name, result.role)
    }
}
