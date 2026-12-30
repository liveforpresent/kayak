package kayak.booking.application.port

import kayak.place.domain.PlaceId

/** 장소를 먼저 잠그려고 잠그기 전에 읽은 값. 잠근 뒤에 달라졌는지 확인해야 한다. */
internal data class BookingLockTarget(val placeId: PlaceId, val version: Long)
