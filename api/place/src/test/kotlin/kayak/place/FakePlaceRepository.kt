package kayak.place

import kayak.place.application.port.PlaceRepository
import kayak.place.domain.Place
import kayak.place.domain.PlaceHistory
import kayak.place.domain.PlaceId

internal class FakePlaceRepository(vararg stored: String) : PlaceRepository {
    val added = mutableListOf<Place>()
    private val ids = stored.map { PlaceId(it) }.toMutableSet()

    override fun findAllIds(): Set<PlaceId> = ids.toSet()

    override fun lockById(id: PlaceId): Place? = added.find { it.id == id }

    override fun findWithoutLock(id: PlaceId): Place? = added.find { it.id == id }

    override fun add(place: Place) {
        check(ids.add(place.id)) { "이미 있는 장소: ${place.id}" }
        added += place
    }

    override fun update(place: Place, history: PlaceHistory): Place = error("쓰지 않는다")
}
