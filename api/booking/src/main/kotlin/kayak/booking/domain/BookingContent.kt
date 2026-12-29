package kayak.booking.domain

/** 예약의 제목과 목적. 관리자가 승인할지 판단하는 근거다(BR-23). */
@ConsistentCopyVisibility
internal data class BookingContent private constructor(val title: String, val purpose: String) {
    companion object {
        private const val MAX_TITLE_LENGTH = 100
        private const val MAX_PURPOSE_LENGTH = 1000

        fun of(title: String, purpose: String): BookingContent =
            BookingContent(clean("제목", title, MAX_TITLE_LENGTH), clean("목적", purpose, MAX_PURPOSE_LENGTH))

        /** 저장된 값을 검사 없이 되살린다. */
        fun restore(title: String, purpose: String): BookingContent = BookingContent(title, purpose)

        private fun clean(name: String, value: String, maxLength: Int): String {
            val text = value.trim()
            requireRule(text.isNotEmpty(), BookingErrorCode.INVALID_REQUEST) { "${name}을 입력해야 합니다." }
            // 이모지처럼 Char 두 개로 표현되는 글자도 하나로 센다.
            requireRule(text.codePointCount(0, text.length) <= maxLength, BookingErrorCode.INVALID_REQUEST) {
                "${name}은 ${maxLength}자까지 쓸 수 있습니다."
            }
            // PostgreSQL의 text에는 NUL 문자를 저장할 수 없다.
            requireRule('\u0000' !in text, BookingErrorCode.INVALID_REQUEST) { "${name}에 쓸 수 없는 문자가 있습니다." }
            return text
        }
    }
}
