package kayak.booking.application.port

import kayak.booking.application.dto.GetBookingHistoryResult
import kayak.booking.application.dto.GetBookingResult
import kayak.booking.application.dto.GetPlaceScheduleResult
import kayak.booking.application.dto.ListAffectedBookingsResult
import kayak.booking.application.dto.ListMyBookingsResult
import kayak.booking.application.dto.ListPendingBookingsResult
import kayak.booking.application.dto.SearchAvailablePlacesQuery
import kayak.booking.domain.BookingId
import kayak.booking.domain.BookingListPeriod
import kayak.booking.domain.BookingPage
import kayak.booking.domain.BookingPeriod
import kayak.booking.domain.SchedulePeriod
import kayak.member.domain.Actor
import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId
import java.time.Instant

/** 화면에 보여줄 예약을 읽는다. 다른 애그리거트의 테이블을 함께 읽을 수 있다(docs/adr/0009_CROSS_AGGREGATE_QUERY.md). */
internal interface BookingQueryRepository {
    /** 없는 예약이면 null이다. */
    fun findBookerId(id: BookingId): MemberId?

    /** 있는 예약의 전체 내용을 읽는다. [viewerId]는 본인 예약을 구분하는 데만 쓴다. */
    fun getDetail(id: BookingId, viewerId: MemberId, now: Instant): GetBookingResult

    /** 최신순으로 읽는다. */
    fun listHistory(id: BookingId): GetBookingHistoryResult

    /** 예정은 시작 시각이 빠른 순, 지난 예약은 늦은 순이다. */
    fun listByBooker(
        bookerId: MemberId,
        period: BookingListPeriod,
        page: BookingPage,
        now: Instant,
    ): ListMyBookingsResult

    /** 모든 승인 대기를 시작 시각, 신청 시각, ID가 빠른 순으로 읽는다. [viewerId]는 본인 예약을 구분하는 데만 쓴다. */
    fun listPending(viewerId: MemberId, page: BookingPage, now: Instant): ListPendingBookingsResult

    /** 끝나지 않은 승인 대기와 확정을 시작 시각순, ID순으로 읽는다. [viewerId]는 본인 예약을 구분하는 데만 쓴다. */
    fun listUnfinishedByPlace(
        placeId: PlaceId,
        viewerId: MemberId,
        page: BookingPage,
        now: Instant,
    ): ListAffectedBookingsResult

    /** 기간에 일부라도 겹치는 예약을 시작 시각순, ID순으로 읽는다. [viewer]가 볼 수 없는 예약과 내용은 뺀다(BR-04). */
    fun listByPlace(
        placeId: PlaceId,
        period: SchedulePeriod,
        viewer: Actor,
        includeInactive: Boolean,
        now: Instant,
    ): List<GetPlaceScheduleResult.Item>

    /** 장소 조건에 맞고 [period]에 시간대를 차지하는 예약이 없는 장소를 ID순으로 읽는다. */
    fun findPlacesWithoutOverlap(
        query: SearchAvailablePlacesQuery,
        period: BookingPeriod,
        now: Instant,
    ): List<PlaceCandidate>
}
