package kayak.booking.domain

/** 조회하는 시각까지 고려한 상태(BR-27, BR-39). [IN_USE]와 [ENDED]는 저장하지 않는다. */
internal enum class BookingDisplayStatus {
    PENDING,
    CONFIRMED,
    IN_USE,
    ENDED,
    REJECTED,
    CANCELLED,
    EXPIRED,
}
