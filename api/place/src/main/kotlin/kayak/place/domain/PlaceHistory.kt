package kayak.place.domain

import kayak.member.domain.MemberId
import java.time.Instant

/** 장소 설정의 변경 이력. [before]와 [after]에는 바뀐 항목만 담는다(BR-08). */
internal data class PlaceHistory(
    val placeId: PlaceId,
    val actorId: MemberId,
    val before: Map<String, Any?>,
    val after: Map<String, Any?>,
    val occurredAt: Instant,
)
