package kayak.booking.domain

import kayak.common.generateUuid
import kotlin.uuid.Uuid

@JvmInline
internal value class BookingId(val value: Uuid) {
    companion object {
        internal fun generate(): BookingId = BookingId(generateUuid())
    }
}
