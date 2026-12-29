package kayak.booking.adapter.persistence

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import kayak.booking.domain.BookingAction
import kayak.booking.domain.BookingHistory
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

@Entity
@Table(name = "booking_history")
internal class BookingHistoryJpaEntity(
    @Id
    var id: UUID,
    var bookingId: UUID,
    var actorId: UUID?,
    @Enumerated(EnumType.STRING)
    var action: BookingAction,
    var reason: String?,
    @JdbcTypeCode(SqlTypes.JSON)
    var before: Map<String, Any?>,
    @JdbcTypeCode(SqlTypes.JSON)
    var after: Map<String, Any?>,
    var occurredAt: Instant,
) {
    companion object {
        fun from(id: Uuid, history: BookingHistory): BookingHistoryJpaEntity = BookingHistoryJpaEntity(
            id.toJavaUuid(),
            history.bookingId.value.toJavaUuid(),
            history.actorId?.value?.toJavaUuid(),
            history.action,
            history.reason,
            history.before,
            history.after,
            history.occurredAt,
        )
    }
}
