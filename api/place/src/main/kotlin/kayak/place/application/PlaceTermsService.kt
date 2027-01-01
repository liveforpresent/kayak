package kayak.place.application

import kayak.place.application.port.PlaceRepository
import kayak.place.domain.BookingTerms
import kayak.place.domain.PlaceId
import org.springframework.stereotype.Service

/** 예약 조회가 쓰는 장소 설정. 잠그지 않아 읽은 뒤 바뀔 수 있으므로 예약을 저장할 때는 [PlaceLockService]를 쓴다. */
@Service
class PlaceTermsService internal constructor(private val places: PlaceRepository) {
    fun findForQuery(id: PlaceId): BookingTerms {
        val place = places.findWithoutLock(id) ?: throw placeNotFound()
        return place.bookingTerms()
    }
}
