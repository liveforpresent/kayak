package kayak.member.domain

import kayak.common.ErrorCode
import kayak.common.ErrorKind

internal enum class MemberErrorCode(override val kind: ErrorKind) : ErrorCode {
    ADMIN_REQUIRED(ErrorKind.FORBIDDEN),
}
