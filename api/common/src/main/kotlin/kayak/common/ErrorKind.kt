package kayak.common

/** 규칙 위반의 분류. HTTP 상태로 바꾸는 일은 bootstrap이 맡는다. */
enum class ErrorKind {
    INVALID,
    FORBIDDEN,
    NOT_FOUND,
    CONFLICT,
    RULE_VIOLATION,
}
