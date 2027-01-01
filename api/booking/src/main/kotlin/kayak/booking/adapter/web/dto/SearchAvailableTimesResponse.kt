package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.SearchAvailableTimesResult
import java.time.OffsetDateTime

/** [checkedAt]은 판단한 시각이다. 그 뒤에 다른 사람이 예약할 수 있다. */
internal data class SearchAvailableTimesResponse(val checkedAt: OffsetDateTime, val times: List<AvailableTime>) {
    data class AvailableTime(val startAt: OffsetDateTime, val endAt: OffsetDateTime)

    companion object {
        fun from(result: SearchAvailableTimesResult): SearchAvailableTimesResponse = SearchAvailableTimesResponse(
            result.checkedAt.inKorea(),
            result.times.map { AvailableTime(it.startAt.inKorea(), it.endAt.inKorea()) },
        )
    }
}
