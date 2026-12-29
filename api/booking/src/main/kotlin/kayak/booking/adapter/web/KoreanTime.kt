package kayak.booking.adapter.web

import kayak.booking.domain.KOREA
import java.time.Instant
import java.time.OffsetDateTime

/** 응답의 시각은 한국 시간이다. 예: `2027-01-05T10:00:00+09:00` */
internal fun Instant.inKorea(): OffsetDateTime = atZone(KOREA).toOffsetDateTime()
