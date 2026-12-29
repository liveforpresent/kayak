package kayak.booking.domain

/** 저장하는 상태(BR-39). 화면에 보여줄 상태는 [BookingDisplayStatus]다. */
internal enum class BookingStatus {
    PENDING,
    CONFIRMED,
    REJECTED,
    CANCELLED,
    EXPIRED,
}
