package kayak.booking.adapter.persistence

import kayak.booking.application.dto.ListMyBookingsResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.BookingId
import kayak.booking.domain.BookingListPeriod
import kayak.booking.domain.BookingPage
import kayak.booking.domain.BookingStatus
import kayak.booking.domain.displayAt
import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

@Repository
internal class BookingQueryPersistenceAdapter(private val jdbc: JdbcClient) : BookingQueryRepository {
    override fun listByBooker(
        bookerId: MemberId,
        period: BookingListPeriod,
        page: BookingPage,
        now: Instant,
    ): ListMyBookingsResult {
        val (condition, order) = when (period) {
            BookingListPeriod.UPCOMING -> "b.original_end_at > :now" to "b.start_at, b.id"
            BookingListPeriod.PAST -> "b.original_end_at <= :now" to "b.start_at DESC, b.id DESC"
        }
        val where = "WHERE b.booker_id = :bookerId AND $condition"
        // PostgreSQL 드라이버는 Instant를 매개변수로 받지 않는다.
        val params = mapOf("bookerId" to bookerId.value.toJavaUuid(), "now" to now.atOffset(ZoneOffset.UTC))

        val bookings = jdbc.sql("$SELECT_WITH_PLACE $where ORDER BY $order LIMIT :size OFFSET :offset")
            .params(params)
            .param("size", page.size)
            .param("offset", page.offset)
            .query { row, _ -> row.toItem(now) }
            .list()
        val totalCount = jdbc.sql("SELECT count(*) FROM booking b $where")
            .params(params)
            .query(Long::class.java)
            .single()
        return ListMyBookingsResult(bookings, page.page, page.size, totalCount)
    }

    private fun ResultSet.toItem(now: Instant): ListMyBookingsResult.Item {
        val startAt = instant("start_at")
        val endAt = instant("end_at")
        return ListMyBookingsResult.Item(
            id = BookingId(getObject("id", UUID::class.java).toKotlinUuid()),
            placeId = PlaceId(getString("place_id")),
            placeName = getString("place_name"),
            building = getString("building"),
            floor = getInt("floor"),
            startAt = startAt,
            endAt = endAt,
            title = getString("title"),
            purpose = getString("purpose"),
            attendeeCount = getInt("attendee_count"),
            status = BookingStatus.valueOf(getString("status")).displayAt(now, startAt, endAt),
            createdAt = instant("created_at"),
            version = getLong("version"),
        )
    }

    private fun ResultSet.instant(column: String): Instant = getObject(column, OffsetDateTime::class.java).toInstant()

    private companion object {
        const val SELECT_WITH_PLACE = """
            SELECT b.id, b.place_id, p.name AS place_name, p.building, p.floor, b.start_at, b.end_at,
                   b.title, b.purpose, b.attendee_count, b.status, b.created_at, b.version
            FROM booking b JOIN place p ON p.id = b.place_id
        """
    }
}
