package kayak.booking.adapter.web.dto

import kayak.booking.adapter.web.inKorea
import kayak.booking.application.dto.GetBookingHistoryResult
import kayak.booking.domain.BookingAction
import java.time.Instant
import java.time.OffsetDateTime

internal data class GetBookingHistoryResponse(val changes: List<BookingChange>) {
    /** [actorName]이 null이면 시스템이 만료한 것이다. [before]와 [after]에는 바뀐 항목만 예약 상세와 같은 이름과 형식으로 담는다. */
    data class BookingChange(
        val actorName: String?,
        val changedAt: OffsetDateTime,
        val action: BookingAction,
        val reason: String?,
        val before: Map<String, Any?>,
        val after: Map<String, Any?>,
    )

    companion object {
        private val TIMES = setOf("startAt", "endAt")

        fun from(result: GetBookingHistoryResult): GetBookingHistoryResponse =
            GetBookingHistoryResponse(result.changes.map { it.toChange() })

        private fun GetBookingHistoryResult.Item.toChange() =
            BookingChange(actorName, changedAt.inKorea(), action, reason, before.withKoreanTimes(), after.withKoreanTimes())

        /** 이력에는 예약 시각이 UTC 글자로 저장되어 있다. */
        private fun Map<String, Any?>.withKoreanTimes(): Map<String, Any?> =
            mapValues { (name, value) -> if (name in TIMES) Instant.parse(value as String).inKorea() else value }
    }
}
