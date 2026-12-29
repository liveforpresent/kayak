package kayak.place.application

import kayak.place.application.dto.SearchPlacesQuery
import kayak.place.application.dto.SearchPlacesResult
import kayak.place.application.port.PlaceQueryRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 시간대 없이 장소를 찾는다. 점검 중인 장소도 상태와 함께 나온다(UC-12, BR-05). */
@Service
internal class SearchPlacesUseCase(private val places: PlaceQueryRepository) {
    @Transactional(readOnly = true)
    fun execute(query: SearchPlacesQuery): SearchPlacesResult = places.search(query)
}
