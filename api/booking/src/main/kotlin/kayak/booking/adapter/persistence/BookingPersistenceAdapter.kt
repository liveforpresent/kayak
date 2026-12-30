package kayak.booking.adapter.persistence

import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceException
import kayak.booking.application.port.BookingLockTarget
import kayak.booking.application.port.BookingRepository
import kayak.booking.domain.BOOKER_OVERLAP_MESSAGE
import kayak.booking.domain.Booking
import kayak.booking.domain.BookingErrorCode
import kayak.booking.domain.BookingHistory
import kayak.booking.domain.BookingId
import kayak.booking.domain.BookingPeriod
import kayak.booking.domain.PLACE_OVERLAP_MESSAGE
import kayak.common.DomainException
import kayak.common.generateUuid
import kayak.member.domain.MemberId
import kayak.place.domain.PlaceId
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

@Repository
internal class BookingPersistenceAdapter(
    private val jpa: BookingJpaRepository,
    private val entityManager: EntityManager,
) : BookingRepository {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun lockOverlappingPending(
        placeId: PlaceId,
        bookerId: MemberId,
        period: BookingPeriod,
    ): List<Booking> =
        jpa.lockOverlappingPending(placeId.value, bookerId.value.toJavaUuid(), period.startAt, period.endAt)
            .map { it.toDomain() }

    override fun lockWithOverlappingPending(
        id: BookingId,
        placeId: PlaceId,
        bookerId: MemberId,
        startAt: Instant,
        endAt: Instant,
    ): List<Booking> =
        jpa.lockWithOverlappingPending(id.value.toJavaUuid(), placeId.value, bookerId.value.toJavaUuid(), startAt, endAt)
            .map { it.toDomain() }

    override fun findLockTarget(id: BookingId): BookingLockTarget? = jpa.findLockTarget(id.value.toJavaUuid())?.let {
        BookingLockTarget(MemberId(it.bookerId.toKotlinUuid()), PlaceId(it.placeId), it.version)
    }

    override fun lockById(id: BookingId): Booking? = jpa.lockById(id.value.toJavaUuid())?.toDomain()

    override fun lockNextStartedPending(now: Instant): Booking? =
        jpa.lockStartedPending(now, Limit.of(1)).singleOrNull()?.toDomain()

    override fun findActiveNear(
        placeId: PlaceId,
        bookerId: MemberId,
        startAt: Instant,
        endAt: Instant,
        marginMinutes: Int,
    ): List<Booking> {
        val from = startAt.minus(marginMinutes.toLong(), ChronoUnit.MINUTES)
        val until = endAt.plus(marginMinutes.toLong(), ChronoUnit.MINUTES)
        return jpa.findActiveBetween(placeId.value, bookerId.value.toJavaUuid(), from, until).map { it.toDomain() }
    }

    override fun add(booking: Booking): Booking {
        val entity = BookingJpaEntity.from(booking)
        entityManager.persist(entity)
        flush()
        return entity.toDomain()
    }

    override fun update(booking: Booking, history: BookingHistory): Booking {
        val entity = checkNotNull(entityManager.find(BookingJpaEntity::class.java, booking.id.value.toJavaUuid()))
        entity.apply(booking)
        entityManager.persist(BookingHistoryJpaEntity.from(generateUuid(), history))
        flush()
        return entity.toDomain()
    }

    /** 사전 검사를 통과했는데 DB의 겹침 제약에 걸리면 같은 이유로 거절한다. 잠금 절차에 빈틈이 있다는 뜻이므로 로그를 남긴다. */
    private fun flush() {
        try {
            entityManager.flush()
        } catch (exception: PersistenceException) {
            val causes = generateSequence<Throwable>(exception) { it.cause }.map { it.message.orEmpty() }.toList()
            val overlap = OVERLAPS.entries.find { (constraint, _) -> causes.any { constraint in it } } ?: throw exception
            log.warn("사전 검사를 통과한 예약이 {} 제약에 걸렸습니다.", overlap.key)
            throw DomainException(overlap.value.first, overlap.value.second)
        }
    }

    private companion object {
        val OVERLAPS = mapOf(
            "ex_booking_place" to (BookingErrorCode.PLACE_TIME_OVERLAP to PLACE_OVERLAP_MESSAGE),
            "ex_booking_booker" to (BookingErrorCode.BOOKER_TIME_OVERLAP to BOOKER_OVERLAP_MESSAGE),
        )
    }
}
