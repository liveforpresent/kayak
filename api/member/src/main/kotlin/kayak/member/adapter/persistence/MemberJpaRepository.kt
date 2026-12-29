package kayak.member.adapter.persistence

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query

internal interface MemberJpaRepository : JpaRepository<MemberJpaEntity, Long> {
    fun findByLoginId(loginId: String): MemberJpaEntity?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MemberJpaEntity m WHERE m.id = :id")
    fun lockById(id: Long): MemberJpaEntity?

    @Query("SELECT nextval('member_id_seq')", nativeQuery = true)
    fun nextId(): Long
}
