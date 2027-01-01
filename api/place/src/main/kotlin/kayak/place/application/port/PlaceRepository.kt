package kayak.place.application.port

import kayak.place.domain.Place
import kayak.place.domain.PlaceHistory
import kayak.place.domain.PlaceId

internal interface PlaceRepository {
    fun findAllIds(): Set<PlaceId>

    /** 다른 트랜잭션이 이 장소를 바꾸거나 잠그지 못하게 잠그고 읽는다. */
    fun lockById(id: PlaceId): Place?

    /** 잠그지 않고 읽는다. 읽은 값으로 저장할 내용을 정하지 않는다. */
    fun findWithoutLock(id: PlaceId): Place?

    fun add(place: Place)

    /** 바뀐 설정과 이력을 함께 저장하고, 새 버전이 담긴 장소를 돌려준다. */
    fun update(place: Place, history: PlaceHistory): Place
}
