package kayak.booking.adapter.persistence

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import kayak.booking.domain.BookingAction
import kayak.booking.domain.BookingHistory
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant

@Entity
@Table(name = "booking_history")
internal class BookingHistoryJpaEntity(
    var bookingId: Long,
    var actorId: Long?,
    @Enumerated(EnumType.STRING)
    var action: BookingAction,
    var reason: String?,
    @JdbcTypeCode(SqlTypes.JSON)
    var before: Map<String, Any?>,
    @JdbcTypeCode(SqlTypes.JSON)
    var after: Map<String, Any?>,
    var occurredAt: Instant,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null

    companion object {
        fun from(history: BookingHistory): BookingHistoryJpaEntity = BookingHistoryJpaEntity(
            history.bookingId.value,
            history.actorId?.value,
            history.action,
            history.reason,
            history.before,
            history.after,
            history.occurredAt,
        )
    }
}
