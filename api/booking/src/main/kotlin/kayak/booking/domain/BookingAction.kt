package kayak.booking.domain

/** 이력에 남기는 동작. 신청은 남기지 않는다(docs/adr/0010_HISTORY_STORAGE.md). */
internal enum class BookingAction {
    APPROVE,
    REJECT,
    CHANGE,
    CANCEL,
    RETURN_EARLY,
    END_EARLY,
    EXPIRE,
}
