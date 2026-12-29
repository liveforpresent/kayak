package kayak.member.application.dto

import kayak.member.domain.Role

internal data class AddInitialMembersCommand(val members: List<InitialMember>) {
    data class InitialMember(val loginId: String, val name: String, val role: Role, val passwordHash: String)
}
