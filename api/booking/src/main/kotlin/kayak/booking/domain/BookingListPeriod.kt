package kayak.booking.domain

/** "내 예약"의 구분. 원래 종료 시각이 지났는지로 나눈다(BR-45). */
internal enum class BookingListPeriod {
    UPCOMING,
    PAST,
}
