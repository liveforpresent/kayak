package kayak.place.adapter.persistence

import kayak.place.application.dto.GetPlaceHistoryResult
import kayak.place.application.dto.SearchPlacesQuery
import kayak.place.application.dto.SearchPlacesResult
import kayak.place.application.port.PlaceQueryRepository
import kayak.place.domain.PlaceId
import kayak.place.domain.PlaceStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.sql.ResultSet
import java.time.OffsetDateTime

@Repository
internal class PlaceQueryPersistenceAdapter(private val jdbc: JdbcClient) : PlaceQueryRepository {
    override fun search(query: SearchPlacesQuery): SearchPlacesResult {
        val places = jdbc.sql(SEARCH)
            .param("building", query.building)
            .param("floor", query.floor)
            .param("attendeeCount", query.attendeeCount)
            .param("amenities", query.amenities.toTypedArray())
            .query { row, _ -> row.toItem(withVersion = query.actor.isAdmin) }
            .list()
        return SearchPlacesResult(places)
    }

    override fun exists(id: PlaceId): Boolean = jdbc.sql("SELECT EXISTS (SELECT 1 FROM place WHERE id = :id)")
        .param("id", id.value)
        .query(Boolean::class.java)
        .single()

    override fun listHistory(id: PlaceId): GetPlaceHistoryResult {
        val changes = jdbc.sql(HISTORY)
            .param("placeId", id.value)
            .query { row, _ -> row.toChange() }
            .list()
        return GetPlaceHistoryResult(changes)
    }

    private fun ResultSet.toChange() = GetPlaceHistoryResult.Item(
        actorName = getString("actor_name"),
        changedAt = getObject("occurred_at", OffsetDateTime::class.java).toInstant(),
        before = values("before"),
        after = values("after"),
    )

    private fun ResultSet.values(column: String): Map<String, Any?> =
        json.readValue(getString(column), object : TypeReference<Map<String, Any?>>() {})

    private fun ResultSet.toItem(withVersion: Boolean) = SearchPlacesResult.Item(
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
        status = PlaceStatus.valueOf(getString("status")),
        note = getString("note"),
        version = if (withVersion) getLong("version") else null,
    )

    private companion object {
        val json = JsonMapper()

        const val SEARCH = """
            SELECT id, name, building, floor, capacity, amenities, open_minute, close_minute,
                   max_booking_minutes, requires_approval, status, note, version
            FROM place
            WHERE (CAST(:building AS text) IS NULL OR building = :building)
              AND (CAST(:floor AS int) IS NULL OR floor = :floor)
              AND (CAST(:attendeeCount AS int) IS NULL OR capacity >= :attendeeCount)
              AND amenities @> CAST(:amenities AS text[])
            ORDER BY id
        """

        const val HISTORY = """
            SELECT m.name AS actor_name, h.occurred_at, h.before, h.after
            FROM place_history h JOIN member m ON m.id = h.actor_id
            WHERE h.place_id = :placeId
            ORDER BY h.occurred_at DESC, h.id DESC
        """
    }
}
