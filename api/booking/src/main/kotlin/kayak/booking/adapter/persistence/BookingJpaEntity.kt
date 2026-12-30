package kayak.booking.adapter.persistence

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import kayak.booking.domain.Booking
import kayak.booking.domain.BookingContent
import kayak.booking.domain.BookingId
import kayak.booking.domain.BookingPeriod
import kayak.booking.domain.BookingStatus
import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId
import java.time.Instant
import java.util.UUID
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

@Entity
@Table(name = "booking")
internal class BookingJpaEntity(
    @Id
    var id: UUID,
    var placeId: String,
    var bookerId: UUID,
    var startAt: Instant,
    var endAt: Instant,
    var originalEndAt: Instant,
    var title: String,
    var purpose: String,
    var attendeeCount: Int,
    @Enumerated(EnumType.STRING)
    var status: BookingStatus,
    var createdAt: Instant,
) {
    @Version
    var version: Long? = null

    fun toDomain(): Booking = Booking.restore(
        BookingId(id.toKotlinUuid()),
        PlaceId(placeId),
        MemberId(bookerId.toKotlinUuid()),
        BookingPeriod(startAt, endAt),
        originalEndAt,
        BookingContent.restore(title, purpose),
        attendeeCount,
        status,
        createdAt,
        checkNotNull(version),
    )

    fun apply(booking: Booking) {
        placeId = booking.placeId.value
        startAt = booking.period.startAt
        endAt = booking.period.endAt
        originalEndAt = booking.originalEndAt
        title = booking.content.title
        purpose = booking.content.purpose
        attendeeCount = booking.attendeeCount
        status = booking.status
    }

    companion object {
        fun from(booking: Booking): BookingJpaEntity = BookingJpaEntity(
            booking.id.value.toJavaUuid(),
            booking.placeId.value,
            booking.bookerId.value.toJavaUuid(),
            booking.period.startAt,
            booking.period.endAt,
            booking.originalEndAt,
            booking.content.title,
            booking.content.purpose,
            booking.attendeeCount,
            booking.status,
            booking.createdAt,
        )
    }
}
