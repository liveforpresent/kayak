package kayak.place.application

import kayak.place.application.dto.GetPlaceHistoryQuery
import kayak.place.application.dto.GetPlaceHistoryResult
import kayak.place.application.port.PlaceQueryRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 장소 설정 이력(UC-21). 관리자만 본다(BR-40). */
@Service
internal class GetPlaceHistoryUseCase(private val places: PlaceQueryRepository) {
    @Transactional(readOnly = true)
    fun execute(query: GetPlaceHistoryQuery): GetPlaceHistoryResult {
        query.actor.requireAdmin()
        if (!places.exists(query.placeId)) throw placeNotFound()
        return places.listHistory(query.placeId)
    }
}
