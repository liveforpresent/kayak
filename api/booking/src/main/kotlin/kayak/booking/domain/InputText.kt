package kayak.booking.domain

/** 앞뒤 공백을 지우고, 비었거나 [maxLength]자를 넘으면 거절한다. */
internal fun cleanText(name: String, value: String, maxLength: Int): String {
    val text = value.trim()
    val endsWithConsonant = (name.last() - '가') % 28 != 0
    requireRule(text.isNotEmpty(), BookingErrorCode.INVALID_REQUEST) {
        "$name${if (endsWithConsonant) "을" else "를"} 입력해야 합니다."
    }
    // 이모지처럼 Char 두 개로 표현되는 글자도 하나로 센다.
    requireRule(text.codePointCount(0, text.length) <= maxLength, BookingErrorCode.INVALID_REQUEST) {
        "$name${if (endsWithConsonant) "은" else "는"} ${maxLength}자까지 쓸 수 있습니다."
    }
    // PostgreSQL의 text에는 NUL 문자를 저장할 수 없다.
    requireRule('\u0000' !in text, BookingErrorCode.INVALID_REQUEST) { "${name}에 쓸 수 없는 문자가 있습니다." }
    return text
}
