package kayak.booking.adapter.persistence

import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.hibernate.jpa.SpecHints
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.Instant
import java.util.UUID

internal interface BookingJpaRepository : JpaRepository<BookingJpaEntity, UUID> {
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
    fun lockOverlappingPending(placeId: String, bookerId: UUID, startAt: Instant, endAt: Instant): List<BookingJpaEntity>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
        """
        SELECT b FROM BookingJpaEntity b
        WHERE b.id = :id
           OR (b.status = PENDING
               AND (b.placeId = :placeId OR b.bookerId = :bookerId)
               AND b.startAt < :endAt AND b.endAt > :startAt)
        ORDER BY b.id
        """,
    )
    fun lockWithOverlappingPending(
        id: UUID,
        placeId: String,
        bookerId: UUID,
        startAt: Instant,
        endAt: Instant,
    ): List<BookingJpaEntity>

    @Query("SELECT b.bookerId AS bookerId, b.placeId AS placeId, b.version AS version FROM BookingJpaEntity b WHERE b.id = :id")
    fun findLockTarget(id: UUID): LockTarget?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM BookingJpaEntity b WHERE b.id = :id")
    fun lockById(id: UUID): BookingJpaEntity?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = SpecHints.HINT_SPEC_LOCK_TIMEOUT, value = SKIP_LOCKED))
    @Query("SELECT b FROM BookingJpaEntity b WHERE b.status = PENDING AND b.startAt <= :now ORDER BY b.startAt, b.id")
    fun lockStartedPending(now: Instant, limit: Limit): List<BookingJpaEntity>

    @Query(
        """
        SELECT b FROM BookingJpaEntity b
        WHERE b.status IN (PENDING, CONFIRMED)
          AND (b.placeId = :placeId OR b.bookerId = :bookerId)
          AND b.startAt <= :until AND b.endAt >= :from
        """,
    )
    fun findActiveBetween(placeId: String, bookerId: UUID, from: Instant, until: Instant): List<BookingJpaEntity>

    interface LockTarget {
        val bookerId: UUID
        val placeId: String
        val version: Long
    }

    private companion object {
        /** Hibernate가 `skip locked`로 바꾸는 값(`org.hibernate.Timeouts.SKIP_LOCKED_MILLI`). */
        const val SKIP_LOCKED = "-2"
    }
}
