package kayak.place.adapter.persistence

import jakarta.persistence.EntityManager
import kayak.place.application.port.PlaceRepository
import kayak.place.domain.Place
import kayak.place.domain.PlaceId
import org.springframework.stereotype.Repository

@Repository
internal class PlacePersistenceAdapter(
    private val jpa: PlaceJpaRepository,
    private val entityManager: EntityManager,
) : PlaceRepository {
    override fun findAllIds(): Set<PlaceId> = jpa.findAllIds().map { PlaceId(it) }.toSet()

    override fun lockById(id: PlaceId): Place? = jpa.lockById(id.value)?.toDomain()

    override fun add(place: Place) {
        entityManager.persist(PlaceJpaEntity.from(place))
        entityManager.flush()
    }
}
