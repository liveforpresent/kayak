package kayak.member.domain

import kayak.common.generateUuid
import kotlin.uuid.Uuid

@JvmInline
value class MemberId(val value: Uuid) {
    companion object {
        internal fun generate(): MemberId = MemberId(generateUuid())
    }
}
