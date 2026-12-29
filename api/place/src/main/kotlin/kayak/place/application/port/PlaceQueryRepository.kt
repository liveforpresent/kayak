package kayak.place.application.port

import kayak.place.application.SearchPlacesQuery
import kayak.place.application.SearchPlacesResult

/** 도메인 객체를 거치지 않는 조회(docs/adr/0009_CROSS_AGGREGATE_QUERY.md). */
internal interface PlaceQueryRepository {
    fun search(query: SearchPlacesQuery): SearchPlacesResult
}
