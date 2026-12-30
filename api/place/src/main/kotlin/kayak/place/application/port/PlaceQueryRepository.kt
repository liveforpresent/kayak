package kayak.place.application.port

import kayak.place.application.dto.GetPlaceHistoryResult
import kayak.place.application.dto.SearchPlacesQuery
import kayak.place.application.dto.SearchPlacesResult
import kayak.place.domain.PlaceId

/** 도메인 객체를 거치지 않는 조회(docs/adr/0009_CROSS_AGGREGATE_QUERY.md). */
internal interface PlaceQueryRepository {
    /** 버전은 관리자가 조회할 때만 넣는다(api/docs/ARCHITECTURE.md 7장). */
    fun search(query: SearchPlacesQuery): SearchPlacesResult

    fun exists(id: PlaceId): Boolean

    /** 최신순으로 읽는다. */
    fun listHistory(id: PlaceId): GetPlaceHistoryResult
}
