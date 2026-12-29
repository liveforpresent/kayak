package kayak.place.adapter.persistence

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

internal interface PlaceJpaRepository : JpaRepository<PlaceJpaEntity, String> {
    @Query("SELECT p.id FROM PlaceJpaEntity p")
    fun findAllIds(): List<String>
}
