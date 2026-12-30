package kayak.place.domain

import kayak.common.DomainException
import kayak.member.domain.MemberId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Instant
import kotlin.uuid.Uuid

class PlaceTest {
    @Test
    fun `BR-07 정원 1명과 최대 시간 30분은 허용한다`() {
        val place = place(capacity = 1, maxBookingMinutes = 30)

        assertEquals(1, place.settings.capacity)
        assertEquals(30, place.settings.maxBookingMinutes)
    }

    @Test
    fun `BR-07 운영시간과 최대 시간은 없을 수 있다`() {
        val place = place(operatingHours = null, maxBookingMinutes = null)

        assertEquals(null, place.settings.operatingHours)
        assertEquals(null, place.settings.maxBookingMinutes)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, -1])
    fun `BR-07 정원이 1명 미만이면 거절한다`(capacity: Int) = assertRejected { place(capacity = capacity) }

    @ParameterizedTest
    @ValueSource(ints = [29, 0, -30])
    fun `BR-07 최대 시간이 30분 미만이면 거절한다`(minutes: Int) = assertRejected { place(maxBookingMinutes = minutes) }

    @ParameterizedTest
    @ValueSource(strings = ["", " "])
    fun `BR-07 ID와 이름과 건물이 비어 있으면 거절한다`(blank: String) {
        assertRejected { place(id = blank) }
        assertRejected { place(name = blank) }
        assertRejected { place(building = blank) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["CLOSED", "active", ""])
    fun `BR-07 모르는 상태는 거절한다`(status: String) = assertRejected { PlaceStatus.of(status) }

    @Test
    fun `BR-07 글자에 NUL 문자가 있으면 거절한다`() {
        val text = "가\u0000"
        assertRejected { place(id = text) }
        assertRejected { place(name = text) }
        assertRejected { place(building = text) }
        assertRejected { place(amenities = listOf("MONITOR", text)) }
        assertRejected { place(note = text) }
    }

    @Test
    fun `BR-08 값이 모두 같으면 바꾸지 않고 다르면 바뀐 항목만 이력에 담는다`() {
        val place = place()
        assertNull(place.changeSettings(place.settings.copy(), ADMIN, NOW))

        val settings = place.settings.copy(operatingHours = null, maxBookingMinutes = 60, status = PlaceStatus.MAINTENANCE)
        val history = place.changeSettings(settings, ADMIN, NOW)

        assertEquals(settings, place.settings)
        assertEquals(true, place.bookingTerms().inMaintenance)
        val before = mapOf(
            "status" to "ACTIVE", "operatingHours" to mapOf("start" to "08:00", "end" to "20:00"), "maxBookingMinutes" to 120,
        )
        val after = mapOf("status" to "MAINTENANCE", "operatingHours" to null, "maxBookingMinutes" to 60)
        assertEquals(PlaceHistory(PlaceId("RM-101"), ADMIN, before, after, NOW), history)
    }

    private fun assertRejected(create: () -> Any) {
        val exception = assertThrows(DomainException::class.java) { create() }
        assertEquals("INVALID_PLACE_SETTINGS", exception.code.name)
    }

    private fun place(
        id: String = "RM-101",
        name: String = "회의실",
        building: String = "본관",
        capacity: Int = 6,
        amenities: List<String> = listOf("STANDING_DESK"),
        operatingHours: OperatingHours? = OperatingHours(480, 1200),
        maxBookingMinutes: Int? = 120,
        note: String? = null,
    ) = Place(
        PlaceId(id), name, building, 3, amenities,
        PlaceSettings(PlaceStatus.ACTIVE, operatingHours, maxBookingMinutes, capacity, requiresApproval = false),
        note,
    )

    private companion object {
        val ADMIN = MemberId(Uuid.fromLongs(0, 1))
        val NOW: Instant = Instant.parse("2027-01-05T01:00:00Z")
    }
}
