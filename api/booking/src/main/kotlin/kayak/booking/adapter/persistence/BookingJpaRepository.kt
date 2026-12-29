package kayak.booking.adapter.persistence

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.time.Instant

internal interface BookingJpaRepository : JpaRepository<BookingJpaEntity, Long> {
    @Query("SELECT nextval('booking_id_seq')", nativeQuery = true)
    fun nextId(): Long

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
        """
        SELECT b FROM BookingJpaEntity b
        WHERE b.status = PENDING
          AND (b.placeId = :placeId OR b.bookerId = :bookerId)
          AND b.startAt < :endAt AND b.endAt > :startAt
        ORDER BY b.id
        """,
    )
    fun lockOverlappingPending(placeId: String, bookerId: Long, startAt: Instant, endAt: Instant): List<BookingJpaEntity>

    @Query(
        """
        SELECT b FROM BookingJpaEntity b
        WHERE b.status IN (PENDING, CONFIRMED)
          AND (b.placeId = :placeId OR b.bookerId = :bookerId)
          AND b.startAt <= :until AND b.endAt >= :from
        """,
    )
    fun findActiveBetween(placeId: String, bookerId: Long, from: Instant, until: Instant): List<BookingJpaEntity>
}
