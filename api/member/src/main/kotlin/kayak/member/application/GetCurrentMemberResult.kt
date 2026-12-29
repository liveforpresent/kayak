package kayak.member.application

import kayak.member.domain.MemberId
import kayak.member.domain.Role

data class GetCurrentMemberResult(val id: MemberId, val name: String, val role: Role)
