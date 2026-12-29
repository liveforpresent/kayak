package kayak.place.application

import kayak.common.DomainException
import kayak.place.application.port.PlaceQueryRepository
import kayak.place.domain.PlaceErrorCode
import kayak.place.domain.PlaceId
import org.springframework.stereotype.Service

/** 장소를 잠그지 않는 조회가 없는 장소를 구분하는 데 쓴다. */
@Service
class PlaceExistenceService internal constructor(private val places: PlaceQueryRepository) {
    fun requireExists(id: PlaceId) {
        if (!places.exists(id)) throw DomainException(PlaceErrorCode.PLACE_NOT_FOUND, "없는 장소입니다.")
    }
}
