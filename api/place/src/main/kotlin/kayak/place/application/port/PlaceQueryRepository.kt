package kayak.place.application.port

import kayak.place.application.dto.SearchPlacesQuery
import kayak.place.application.dto.SearchPlacesResult
import kayak.place.domain.PlaceId

/** 도메인 객체를 거치지 않는 조회(docs/adr/0009_CROSS_AGGREGATE_QUERY.md). */
internal interface PlaceQueryRepository {
    fun search(query: SearchPlacesQuery): SearchPlacesResult

    fun exists(id: PlaceId): Boolean
}
