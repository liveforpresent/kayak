package kayak.member.adapter.persistence

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.util.UUID

internal interface MemberJpaRepository : JpaRepository<MemberJpaEntity, UUID> {
    fun findByLoginId(loginId: String): MemberJpaEntity?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MemberJpaEntity m WHERE m.id = :id")
    fun lockById(id: UUID): MemberJpaEntity?
}
