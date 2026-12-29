package kayak.common

/** 규칙 위반. [message]는 사용자에게 보이므로 타인 예약의 내용이나 내부 정보를 넣지 않는다. */
class DomainException(
    val code: ErrorCode,
    override val message: String,
) : RuntimeException(message)
