package kayak.booking.application.port

import kayak.booking.domain.Booking
import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId

/** 예약자나 장소를 먼저 잠그려고 잠그기 전에 읽은 값. 잠근 뒤에 달라졌는지 확인해야 한다. */
internal data class BookingLockTarget(val bookerId: MemberId, val placeId: PlaceId, val version: Long)

/** 다르면 잠그지 않은 장소의 예약일 수 있다. */
internal fun Booking.isStill(target: BookingLockTarget): Boolean =
    placeId == target.placeId && version == target.version
