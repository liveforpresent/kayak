package kayak.booking.domain

/** 예약의 제목과 목적. 관리자가 승인할지 판단하는 근거다(BR-23). */
@ConsistentCopyVisibility
internal data class BookingContent private constructor(val title: String, val purpose: String) {
    companion object {
        private const val MAX_TITLE_LENGTH = 100
        private const val MAX_PURPOSE_LENGTH = 1000

        fun of(title: String, purpose: String): BookingContent =
            BookingContent(cleanText("제목", title, MAX_TITLE_LENGTH), cleanText("목적", purpose, MAX_PURPOSE_LENGTH))

        /** 저장된 값을 검사 없이 되살린다. */
        fun restore(title: String, purpose: String): BookingContent = BookingContent(title, purpose)
    }
}
