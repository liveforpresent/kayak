package kayak.place.application.port

import kayak.place.domain.Place
import kayak.place.domain.PlaceId

internal interface PlaceRepository {
    fun findAllIds(): Set<PlaceId>

    fun add(place: Place)
}
