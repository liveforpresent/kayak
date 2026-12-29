package kayak.booking.application.port

import kayak.booking.application.dto.ListMyBookingsResult
import kayak.booking.domain.BookingListPeriod
import kayak.booking.domain.BookingPage
import kayak.member.domain.MemberId
import java.time.Instant

/** 화면에 보여줄 예약을 읽는다. 다른 애그리거트의 테이블을 함께 읽을 수 있다(docs/adr/0009_CROSS_AGGREGATE_QUERY.md). */
internal interface BookingQueryRepository {
    /** 예정은 시작 시각이 빠른 순, 지난 예약은 늦은 순이다. */
    fun listByBooker(
        bookerId: MemberId,
        period: BookingListPeriod,
        page: BookingPage,
        now: Instant,
    ): ListMyBookingsResult
}
