package kayak.booking.domain

/** 이용 중에 일찍 끝난 이유. 예약자의 조기 반납(BR-35)이거나 관리자의 조기 종료(BR-36)다. */
internal enum class BookingEarlyEnd {
    RETURN_EARLY,
    END_EARLY,
}
