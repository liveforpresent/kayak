package kayak.member.adapter.persistence

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

internal interface MemberJpaRepository : JpaRepository<MemberJpaEntity, Long> {
    fun findByLoginId(loginId: String): MemberJpaEntity?

    @Query("SELECT nextval('member_id_seq')", nativeQuery = true)
    fun nextId(): Long
}
