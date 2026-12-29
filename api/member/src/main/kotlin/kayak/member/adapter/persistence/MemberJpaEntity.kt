package kayak.member.adapter.persistence

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import kayak.member.domain.Member
import kayak.member.domain.MemberId
import kayak.member.domain.Role
import java.util.UUID
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

@Entity
@Table(name = "member")
internal class MemberJpaEntity(
    @Id
    var id: UUID,
    var loginId: String,
    var name: String,
    @Enumerated(EnumType.STRING)
    var role: Role,
    var passwordHash: String,
) {
    fun toDomain(): Member = Member(MemberId(id.toKotlinUuid()), loginId, name, role, passwordHash)

    companion object {
        fun from(member: Member): MemberJpaEntity =
            MemberJpaEntity(member.id.value.toJavaUuid(), member.loginId, member.name, member.role, member.passwordHash)
    }
}
