package kayak.booking.domain

/** 관리자가 타인의 예약을 거절, 취소, 조기 종료하며 남기는 사유(BR-26, BR-36). */
@ConsistentCopyVisibility
internal data class ProcessingReason private constructor(val text: String) {
    companion object {
        private const val MAX_LENGTH = 1000

        fun of(text: String): ProcessingReason = ProcessingReason(cleanText("사유", text, MAX_LENGTH))
    }
}
