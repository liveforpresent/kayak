package kayak.place.adapter.persistence

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query

internal interface PlaceJpaRepository : JpaRepository<PlaceJpaEntity, String> {
    @Query("SELECT p.id FROM PlaceJpaEntity p")
    fun findAllIds(): List<String>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PlaceJpaEntity p WHERE p.id = :id")
    fun lockById(id: String): PlaceJpaEntity?
}
