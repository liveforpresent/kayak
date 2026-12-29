package kayak.member.adapter.persistence

import jakarta.persistence.EntityManager
import kayak.member.application.port.MemberRepository
import kayak.member.domain.Member
import kayak.member.domain.MemberId
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
internal class MemberPersistenceAdapter(
    private val jpa: MemberJpaRepository,
    private val entityManager: EntityManager,
) : MemberRepository {
    override fun nextId(): MemberId = MemberId(jpa.nextId())

    // ID를 미리 정하므로 jpa.save()는 이미 있는 행으로 보고 먼저 조회한다. 새 행만 넣도록 persist를 쓴다.
    override fun add(member: Member) {
        entityManager.persist(MemberJpaEntity.from(member))
        entityManager.flush()
    }

    override fun findById(id: MemberId): Member? = jpa.findByIdOrNull(id.value)?.toDomain()

    override fun lockById(id: MemberId): Boolean = jpa.lockById(id.value) != null

    override fun findByLoginId(loginId: String): Member? = jpa.findByLoginId(loginId)?.toDomain()
}
