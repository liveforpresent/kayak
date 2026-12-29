package kayak.member.application.dto

import kayak.member.domain.MemberId
import kayak.member.domain.Role

internal data class GetCurrentMemberResult(val id: MemberId, val name: String, val role: Role)
