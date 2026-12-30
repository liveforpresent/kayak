package kayak.place.adapter.web.dto

import kayak.place.application.dto.GetPlaceHistoryResult
import java.time.OffsetDateTime
import java.time.ZoneId

internal data class GetPlaceHistoryResponse(val changes: List<PlaceChange>) {
    /** [before]와 [after]에는 바뀐 항목만 설정 변경 요청과 같은 이름과 형식으로 담는다. */
    data class PlaceChange(
        val actorName: String,
        val changedAt: OffsetDateTime,
        val before: Map<String, Any?>,
        val after: Map<String, Any?>,
    )

    companion object {
        private val KOREA = ZoneId.of("Asia/Seoul")

        fun from(result: GetPlaceHistoryResult): GetPlaceHistoryResponse =
            GetPlaceHistoryResponse(result.changes.map { it.toChange() })

        private fun GetPlaceHistoryResult.Item.toChange() =
            PlaceChange(actorName, changedAt.atZone(KOREA).toOffsetDateTime(), before, after)
    }
}
