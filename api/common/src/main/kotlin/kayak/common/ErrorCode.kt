package kayak.common

/** 애그리거트마다 enum으로 구현한다. [name]은 화면이 구분하는 코드로 응답에 그대로 나간다. */
interface ErrorCode {
    val name: String
    val kind: ErrorKind
}
