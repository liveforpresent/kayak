package kayak.place.adapter.persistence

import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import kayak.place.domain.PlaceHistory
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

@Entity
@Table(name = "place_history")
internal class PlaceHistoryJpaEntity(
    @Id
    var id: UUID,
    var placeId: String,
    var actorId: UUID,
    @JdbcTypeCode(SqlTypes.JSON)
    var before: Map<String, Any?>,
    @JdbcTypeCode(SqlTypes.JSON)
    var after: Map<String, Any?>,
    var occurredAt: Instant,
) {
    companion object {
        fun from(id: Uuid, history: PlaceHistory): PlaceHistoryJpaEntity = PlaceHistoryJpaEntity(
            id.toJavaUuid(),
            history.placeId.value,
            history.actorId.value.toJavaUuid(),
            history.before,
            history.after,
            history.occurredAt,
        )
    }
}
