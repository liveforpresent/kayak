package kayak.place.adapter.persistence

import jakarta.persistence.EntityManager
import kayak.common.generateUuid
import kayak.place.application.port.PlaceRepository
import kayak.place.domain.Place
import kayak.place.domain.PlaceHistory
import kayak.place.domain.PlaceId
import org.springframework.stereotype.Repository

@Repository
internal class PlacePersistenceAdapter(
    private val jpa: PlaceJpaRepository,
    private val entityManager: EntityManager,
) : PlaceRepository {
    override fun findAllIds(): Set<PlaceId> = jpa.findAllIds().map { PlaceId(it) }.toSet()

    override fun lockById(id: PlaceId): Place? = jpa.lockById(id.value)?.toDomain()

    override fun findWithoutLock(id: PlaceId): Place? =
        entityManager.find(PlaceJpaEntity::class.java, id.value)?.toDomain()

    override fun add(place: Place) {
        entityManager.persist(PlaceJpaEntity.from(place))
        entityManager.flush()
    }

    override fun update(place: Place, history: PlaceHistory): Place {
        val entity = checkNotNull(entityManager.find(PlaceJpaEntity::class.java, place.id.value))
        entity.apply(place)
        entityManager.persist(PlaceHistoryJpaEntity.from(generateUuid(), history))
        entityManager.flush()
        return entity.toDomain()
    }
}
