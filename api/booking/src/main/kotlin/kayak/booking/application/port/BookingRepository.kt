package kayak.booking.application.port

import kayak.booking.domain.Booking
import kayak.booking.domain.BookingHistory
import kayak.booking.domain.BookingId
import kayak.booking.domain.BookingPeriod
import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId
import java.time.Instant

internal interface BookingRepository {
    /** 장소나 예약자가 같고 시간이 겹치는 승인 대기를 ID순으로 잠그고 읽는다. */
    fun lockOverlappingPending(placeId: PlaceId, bookerId: MemberId, period: BookingPeriod): List<Booking>

    /** [id]의 예약과, 장소나 예약자가 같고 시간이 겹치는 승인 대기를 함께 ID순으로 잠그고 읽는다. */
    fun lockWithOverlappingPending(
        id: BookingId,
        placeId: PlaceId,
        bookerId: MemberId,
        startAt: Instant,
        endAt: Instant,
    ): List<Booking>

    /** 엔티티를 읽지 않고, 먼저 잠글 예약자와 장소를 찾는 데 필요한 값만 읽는다. 없으면 null이다. */
    fun findLockTarget(id: BookingId): BookingLockTarget?

    /** 잠그고 읽는다. 장소도 잠가야 하면 장소를 먼저 잠근다. 없으면 null이다. */
    fun lockById(id: BookingId): Booking?

    /** 시작 시각이 [now]까지인 승인 대기를 빠른 순으로 하나만 잠그고 읽는다. 다른 요청이 잠근 예약은 건너뛴다. */
    fun lockNextStartedPending(now: Instant): Booking?

    /** 장소나 예약자가 같은 승인 대기와 확정 가운데 시간대의 앞뒤 [marginMinutes]분 안에 닿는 예약을 읽는다. */
    fun findActiveNear(
        placeId: PlaceId,
        bookerId: MemberId,
        startAt: Instant,
        endAt: Instant,
        marginMinutes: Int,
    ): List<Booking>

    /** 저장한 예약을 버전과 함께 돌려준다. */
    fun add(booking: Booking): Booking

    /** 바뀐 예약과 그 이력을 함께 저장하고, 예약을 새 버전과 함께 돌려준다. */
    fun update(booking: Booking, history: BookingHistory): Booking
}
