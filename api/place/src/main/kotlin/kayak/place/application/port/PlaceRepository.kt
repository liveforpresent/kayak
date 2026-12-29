package kayak.place.application.port

import kayak.place.domain.Place
import kayak.place.domain.PlaceId

internal interface PlaceRepository {
    fun findAllIds(): Set<PlaceId>

    /** 다른 트랜잭션이 이 장소를 바꾸거나 잠그지 못하게 잠그고 읽는다. */
    fun lockById(id: PlaceId): Place?

    fun add(place: Place)
}
