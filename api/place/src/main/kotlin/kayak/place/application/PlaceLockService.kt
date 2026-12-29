package kayak.place.application

import kayak.common.DomainException
import kayak.place.application.port.PlaceRepository
import kayak.place.domain.BookingTerms
import kayak.place.domain.PlaceErrorCode
import kayak.place.domain.PlaceId
import org.springframework.stereotype.Service

/** 예약이 쓰는 장소 잠금. 같은 장소의 신청, 승인, 설정 변경을 차례로 처리하게 한다(docs/adr/0003_BOOKING_CONCURRENCY.md). */
@Service
class PlaceLockService internal constructor(private val places: PlaceRepository) {
    /** 호출한 쪽의 트랜잭션이 끝날 때까지 잠근다. 예약자를 먼저 잠근 뒤에 부른다. */
    fun lockForBooking(id: PlaceId): BookingTerms {
        val place = places.lockById(id) ?: throw DomainException(PlaceErrorCode.PLACE_NOT_FOUND, "없는 장소입니다.")
        return place.bookingTerms()
    }
}
