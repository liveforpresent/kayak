package kayak.booking.domain

/** 예약 목록에서 가져올 페이지. [page]는 0부터 센다(BR-46). */
internal data class BookingPage(val page: Int, val size: Int) {
    val offset: Long get() = page.toLong() * size

    init {
        requireRule(page >= 0, BookingErrorCode.INVALID_REQUEST) { "페이지는 0부터입니다." }
        requireRule(size >= 1, BookingErrorCode.INVALID_REQUEST) { "한 페이지는 1건 이상이어야 합니다." }
        requireRule(size <= MAX_SIZE, BookingErrorCode.QUERY_LIMIT_EXCEEDED) {
            "한 페이지에 ${MAX_SIZE}건까지 조회할 수 있습니다."
        }
    }

    companion object {
        const val DEFAULT_SIZE = 20
        private const val MAX_SIZE = 100
    }
}
