package kayak.place.adapter.persistence

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import kayak.place.domain.OperatingHours
import kayak.place.domain.Place
import kayak.place.domain.PlaceId
import kayak.place.domain.PlaceStatus
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes

@Entity
@Table(name = "place")
internal class PlaceJpaEntity(
    @Id
    var id: String,
    var name: String,
    var building: String,
    var floor: Int,
    var capacity: Int,
    @JdbcTypeCode(SqlTypes.ARRAY)
    var amenities: List<String>,
    var openMinute: Int?,
    var closeMinute: Int?,
    var maxBookingMinutes: Int?,
    var requiresApproval: Boolean,
    @Enumerated(EnumType.STRING)
    var status: PlaceStatus,
    var note: String?,
) {
    @Version
    var version: Long? = null

    fun toDomain(): Place {
        val open = openMinute
        val close = closeMinute
        return Place(
            PlaceId(id),
            name,
            building,
            floor,
            capacity,
            amenities,
            if (open == null || close == null) null else OperatingHours(open, close),
            maxBookingMinutes,
            requiresApproval,
            status,
            note,
        )
    }

    companion object {
        fun from(place: Place): PlaceJpaEntity = PlaceJpaEntity(
            place.id.value,
            place.name,
            place.building,
            place.floor,
            place.capacity,
            place.amenities,
            place.operatingHours?.openMinute,
            place.operatingHours?.closeMinute,
            place.maxBookingMinutes,
            place.requiresApproval,
            place.status,
            place.note,
        )
    }
}
