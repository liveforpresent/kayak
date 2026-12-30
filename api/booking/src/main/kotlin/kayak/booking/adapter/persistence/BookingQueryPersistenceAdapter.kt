package kayak.booking.adapter.persistence

import kayak.booking.application.dto.GetBookingHistoryResult
import kayak.booking.application.dto.GetBookingResult
import kayak.booking.application.dto.GetPlaceScheduleResult
import kayak.booking.application.dto.ListAffectedBookingsResult
import kayak.booking.application.dto.ListMyBookingsResult
import kayak.booking.application.dto.ListPendingBookingsResult
import kayak.booking.application.dto.SearchAvailablePlacesQuery
import kayak.booking.application.dto.SearchAvailablePlacesResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.application.port.PlaceCandidate
import kayak.booking.domain.BookingAction
import kayak.booking.domain.BookingEarlyEnd
import kayak.booking.domain.BookingId
import kayak.booking.domain.BookingListPeriod
import kayak.booking.domain.BookingPage
import kayak.booking.domain.BookingPeriod
import kayak.booking.domain.BookingStatus
import kayak.booking.domain.SchedulePeriod
import kayak.booking.domain.canSeeDetailsOf
import kayak.booking.domain.displayAt
import kayak.member.domain.Actor
import kayak.member.domain.MemberId
import kayak.place.domain.BookingTerms
import kayak.place.domain.OperatingHours
import kayak.place.domain.PlaceId
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

@Repository
internal class BookingQueryPersistenceAdapter(private val jdbc: JdbcClient) : BookingQueryRepository {
    override fun findBookerId(id: BookingId): MemberId? = jdbc.sql("SELECT booker_id FROM booking WHERE id = :id")
        .param("id", id.value.toJavaUuid())
        .query(UUID::class.java)
        .optional()
        .map { MemberId(it.toKotlinUuid()) }
        .orElse(null)

    override fun getDetail(id: BookingId, viewerId: MemberId, now: Instant): GetBookingResult = jdbc.sql(DETAIL)
        .param("id", id.value.toJavaUuid())
        .param("viewerId", viewerId.value.toJavaUuid())
        .query { row, _ -> row.toDetail(now) }
        .single()

    override fun listHistory(id: BookingId): GetBookingHistoryResult {
        val changes = jdbc.sql(HISTORY)
            .param("id", id.value.toJavaUuid())
            .query { row, _ -> row.toChange() }
            .list()
        return GetBookingHistoryResult(changes)
    }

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

    override fun listPending(viewerId: MemberId, page: BookingPage, now: Instant): ListPendingBookingsResult {
        val nowParam = now.atOffset(ZoneOffset.UTC)
        val bookings = jdbc.sql("$SELECT_PENDING WHERE $IS_PENDING ORDER BY b.start_at, b.created_at, b.id LIMIT :size OFFSET :offset")
            .param("viewerId", viewerId.value.toJavaUuid())
            .param("now", nowParam)
            .param("size", page.size)
            .param("offset", page.offset)
            .query { row, _ -> row.toPendingItem() }
            .list()
        val totalCount = jdbc.sql("SELECT count(*) FROM booking b WHERE $IS_PENDING")
            .param("now", nowParam)
            .query(Long::class.java)
            .single()
        return ListPendingBookingsResult(bookings, page.page, page.size, totalCount)
    }

    override fun listUnfinishedByPlace(
        placeId: PlaceId,
        viewerId: MemberId,
        page: BookingPage,
        now: Instant,
    ): ListAffectedBookingsResult {
        val params = mapOf("placeId" to placeId.value, "now" to now.atOffset(ZoneOffset.UTC))
        val bookings = jdbc.sql("$SELECT_AFFECTED WHERE $IS_UNFINISHED_AT_PLACE ORDER BY b.start_at, b.id LIMIT :size OFFSET :offset")
            .params(params)
            .param("viewerId", viewerId.value.toJavaUuid())
            .param("size", page.size)
            .param("offset", page.offset)
            .query { row, _ -> row.toAffectedItem(now) }
            .list()
        val totalCount = jdbc.sql("SELECT count(*) FROM booking b WHERE $IS_UNFINISHED_AT_PLACE")
            .params(params)
            .query(Long::class.java)
            .single()
        return ListAffectedBookingsResult(bookings, page.page, page.size, totalCount)
    }

    override fun listByPlace(
        placeId: PlaceId,
        period: SchedulePeriod,
        viewer: Actor,
        includeInactive: Boolean,
        now: Instant,
    ): List<GetPlaceScheduleResult.Item> = jdbc.sql(if (includeInactive) SCHEDULE_WITH_INACTIVE else SCHEDULE)
        .param("placeId", placeId.value)
        .param("startAt", period.startAt.atOffset(ZoneOffset.UTC))
        .param("endAt", period.endAt.atOffset(ZoneOffset.UTC))
        .param("viewerId", viewer.id.value.toJavaUuid())
        .param("viewerIsAdmin", viewer.isAdmin)
        .param("includeInactive", includeInactive)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query { row, _ -> row.toScheduleItem(viewer, now) }
        .list()

    override fun findPlacesWithoutOverlap(
        query: SearchAvailablePlacesQuery,
        period: BookingPeriod,
        now: Instant,
    ): List<PlaceCandidate> = jdbc.sql(PLACES_WITHOUT_OVERLAP)
        .param("building", query.building)
        .param("floor", query.floor)
        .param("attendeeCount", query.attendeeCount)
        .param("amenities", query.amenities.toTypedArray())
        .param("startAt", period.startAt.atOffset(ZoneOffset.UTC))
        .param("endAt", period.endAt.atOffset(ZoneOffset.UTC))
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query { row, _ -> row.toCandidate() }
        .list()

    private fun ResultSet.toDetail(now: Instant): GetBookingResult {
        val startAt = instant("start_at")
        val endAt = instant("end_at")
        return GetBookingResult(
            id = BookingId(getObject("id", UUID::class.java).toKotlinUuid()),
            placeId = PlaceId(getString("place_id")),
            placeName = getString("place_name"),
            building = getString("building"),
            floor = getInt("floor"),
            startAt = startAt,
            endAt = endAt,
            bookerName = getString("booker_name"),
            bookedByMe = getBoolean("booked_by_me"),
            title = getString("title"),
            purpose = getString("purpose"),
            attendeeCount = getInt("attendee_count"),
            status = BookingStatus.valueOf(getString("status")).displayAt(now, startAt, endAt),
            reason = getString("reason"),
            earlyEnd = getString("early_end")?.let { BookingEarlyEnd.valueOf(it) },
            createdAt = instant("created_at"),
            version = getLong("version"),
        )
    }

    private fun ResultSet.toChange() = GetBookingHistoryResult.Item(
        actorName = getString("actor_name"),
        changedAt = instant("occurred_at"),
        action = BookingAction.valueOf(getString("action")),
        reason = getString("reason"),
        before = values("before"),
        after = values("after"),
    )

    private fun ResultSet.values(column: String): Map<String, Any?> =
        json.readValue(getString(column), object : TypeReference<Map<String, Any?>>() {})

    private fun ResultSet.toPendingItem() = ListPendingBookingsResult.Item(
        id = BookingId(getObject("id", UUID::class.java).toKotlinUuid()),
        placeId = PlaceId(getString("place_id")),
        placeName = getString("place_name"),
        building = getString("building"),
        floor = getInt("floor"),
        startAt = instant("start_at"),
        endAt = instant("end_at"),
        bookerName = getString("booker_name"),
        bookedByMe = getBoolean("booked_by_me"),
        title = getString("title"),
        purpose = getString("purpose"),
        attendeeCount = getInt("attendee_count"),
        createdAt = instant("created_at"),
        version = getLong("version"),
    )

    private fun ResultSet.toAffectedItem(now: Instant): ListAffectedBookingsResult.Item {
        val startAt = instant("start_at")
        val endAt = instant("end_at")
        return ListAffectedBookingsResult.Item(
            id = BookingId(getObject("id", UUID::class.java).toKotlinUuid()),
            startAt = startAt,
            endAt = endAt,
            bookerName = getString("booker_name"),
            bookedByMe = getBoolean("booked_by_me"),
            title = getString("title"),
            purpose = getString("purpose"),
            attendeeCount = getInt("attendee_count"),
            status = BookingStatus.valueOf(getString("status")).displayAt(now, startAt, endAt),
            version = getLong("version"),
        )
    }

    private fun ResultSet.toScheduleItem(viewer: Actor, now: Instant): GetPlaceScheduleResult.Item {
        val startAt = instant("start_at")
        val endAt = instant("end_at")
        val bookerId = MemberId(getObject("booker_id", UUID::class.java).toKotlinUuid())
        val details = if (viewer.canSeeDetailsOf(bookerId)) toDetails(startAt, endAt, now) else null
        return GetPlaceScheduleResult.Item(startAt, endAt, getString("booker_name"), details)
    }

    private fun ResultSet.toDetails(startAt: Instant, endAt: Instant, now: Instant) = GetPlaceScheduleResult.Details(
        id = BookingId(getObject("id", UUID::class.java).toKotlinUuid()),
        title = getString("title"),
        purpose = getString("purpose"),
        attendeeCount = getInt("attendee_count"),
        status = BookingStatus.valueOf(getString("status")).displayAt(now, startAt, endAt),
        version = getLong("version"),
    )

    private fun ResultSet.toCandidate(): PlaceCandidate {
        val item = SearchAvailablePlacesResult.Item(
            id = PlaceId(getString("id")),
            name = getString("name"),
            building = getString("building"),
            floor = getInt("floor"),
            capacity = getInt("capacity"),
            amenities = (getArray("amenities").array as Array<*>).map { it as String },
            openMinute = getObject("open_minute") as Int?,
            closeMinute = getObject("close_minute") as Int?,
            maxBookingMinutes = getObject("max_booking_minutes") as Int?,
            requiresApproval = getBoolean("requires_approval"),
            status = getString("status"),
            note = getString("note"),
        )
        val terms = BookingTerms(
            capacity = item.capacity,
            operatingHours = item.openMinute?.let { OperatingHours(it, checkNotNull(item.closeMinute)) },
            maxBookingMinutes = item.maxBookingMinutes,
            requiresApproval = item.requiresApproval,
            inMaintenance = item.status == "MAINTENANCE",
        )
        return PlaceCandidate(item, terms)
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
            reason = getString("reason"),
            earlyEnd = getString("early_end")?.let { BookingEarlyEnd.valueOf(it) },
            createdAt = instant("created_at"),
            version = getLong("version"),
        )
    }

    private fun ResultSet.instant(column: String): Instant = getObject(column, OffsetDateTime::class.java).toInstant()

    private companion object {
        val json = JsonMapper()

        /** 예약의 내용과 처리 결과. 해당하는 이력은 하나뿐이다. 서버 시각이 뒤로 가 두 번 끝낸 예약이 있어도 조회가 실패하지 않도록 마지막 것만 읽는다. */
        const val CONTENT_WITH_RESULT = """
                   b.id, b.place_id, p.name AS place_name, p.building, p.floor, b.start_at, b.end_at,
                   b.title, b.purpose, b.attendee_count, b.status, b.created_at, b.version,
                   (SELECT h.reason FROM booking_history h
                    WHERE h.booking_id = b.id AND h.action IN ('REJECT', 'CANCEL', 'END_EARLY')
                    ORDER BY h.id DESC LIMIT 1) AS reason,
                   (SELECT h.action FROM booking_history h
                    WHERE h.booking_id = b.id AND h.action IN ('RETURN_EARLY', 'END_EARLY')
                    ORDER BY h.id DESC LIMIT 1) AS early_end
        """

        const val SELECT_WITH_PLACE = "SELECT $CONTENT_WITH_RESULT FROM booking b JOIN place p ON p.id = b.place_id"

        const val DETAIL = """
            SELECT m.name AS booker_name, b.booker_id = :viewerId AS booked_by_me, $CONTENT_WITH_RESULT
            FROM booking b JOIN place p ON p.id = b.place_id JOIN member m ON m.id = b.booker_id
            WHERE b.id = :id
        """

        /** 시스템이 만료한 이력에는 처리자가 없다. */
        const val HISTORY = """
            SELECT m.name AS actor_name, h.occurred_at, h.action, h.reason, h.before, h.after
            FROM booking_history h LEFT JOIN member m ON m.id = h.actor_id
            WHERE h.booking_id = :id
            ORDER BY h.occurred_at DESC, h.id DESC
        """

        /** 시작 시각이 지난 승인 대기는 만료로 본다(BR-27). */
        const val IS_PENDING = "(b.status = 'PENDING' AND b.start_at > :now)"

        const val SELECT_PENDING = """
            SELECT b.id, b.place_id, p.name AS place_name, p.building, p.floor, b.start_at, b.end_at,
                   m.name AS booker_name, b.booker_id = :viewerId AS booked_by_me,
                   b.title, b.purpose, b.attendee_count, b.created_at, b.version
            FROM booking b JOIN place p ON p.id = b.place_id JOIN member m ON m.id = b.booker_id
        """

        /** 시간대를 차지하는 예약. */
        const val OCCUPIES_TIME = "(b.status = 'CONFIRMED' OR $IS_PENDING)"

        /**
         * 시간대를 차지하는 예약의 시간이 주어진 범위와 겹치는지. 뒤에 범위를 붙여 쓴다.
         * 겹침 제약(ex_booking_place)의 인덱스에서 시간까지 찾도록 상태와 범위를 제약과 같은 형태로 적는다.
         */
        const val OCCUPIES_TIME_IN = """
            b.status IN ('PENDING', 'CONFIRMED') AND $OCCUPIES_TIME AND tstzrange(b.start_at, b.end_at, '[)') &&
        """

        const val IS_UNFINISHED_AT_PLACE = "b.place_id = :placeId AND $OCCUPIES_TIME_IN tstzrange(:now, NULL, '[)')"

        const val SELECT_AFFECTED = """
            SELECT b.id, b.start_at, b.end_at, m.name AS booker_name, b.booker_id = :viewerId AS booked_by_me,
                   b.title, b.purpose, b.attendee_count, b.status, b.version
            FROM booking b JOIN member m ON m.id = b.booker_id
        """

        const val SELECT_SCHEDULE = """
            SELECT b.id, b.booker_id, m.name AS booker_name, b.start_at, b.end_at,
                   b.title, b.purpose, b.attendee_count, b.status, b.version
            FROM booking b JOIN member m ON m.id = b.booker_id
            WHERE b.place_id = :placeId AND (:viewerIsAdmin OR b.booker_id = :viewerId OR b.end_at > :now)
        """

        const val SCHEDULE = """
            $SELECT_SCHEDULE AND $OCCUPIES_TIME_IN tstzrange(:startAt, :endAt, '[)')
            ORDER BY b.start_at, b.id
        """

        /**
         * 거절, 취소, 만료는 겹침 제약의 인덱스에 없어 시간으로 바로 찾지 못한다.
         * `:includeInactive` 조건은 항상 참이지만 지우지 않는다. 지우면 반복해서 실행할 때 더 느린 계획으로 바뀐다
         * (api/docs/performance/0001_BOOKING_TIME_RANGE_QUERY.md).
         */
        const val SCHEDULE_WITH_INACTIVE = """
            $SELECT_SCHEDULE AND b.start_at < :endAt AND b.end_at > :startAt AND (:includeInactive OR $OCCUPIES_TIME)
            ORDER BY b.start_at, b.id
        """

        const val PLACES_WITHOUT_OVERLAP = """
            SELECT p.id, p.name, p.building, p.floor, p.capacity, p.amenities, p.open_minute, p.close_minute,
                   p.max_booking_minutes, p.requires_approval, p.status, p.note
            FROM place p
            WHERE (CAST(:building AS text) IS NULL OR p.building = :building)
              AND (CAST(:floor AS int) IS NULL OR p.floor = :floor)
              AND (CAST(:attendeeCount AS int) IS NULL OR p.capacity >= :attendeeCount)
              AND p.amenities @> CAST(:amenities AS text[])
              AND NOT EXISTS (
                  SELECT 1 FROM booking b
                  WHERE b.place_id = p.id AND $OCCUPIES_TIME_IN tstzrange(:startAt, :endAt, '[)')
              )
            ORDER BY p.id
        """
    }
}
