package kayak.place.application

import kayak.place.FakePlaceRepository
import kayak.place.application.dto.ImportPlacesCommand
import kayak.place.application.dto.ImportPlacesCommand.OperatingHoursData
import kayak.place.application.dto.ImportPlacesCommand.PlaceData
import kayak.place.application.dto.ImportPlacesResult
import kayak.place.domain.OperatingHours
import kayak.place.domain.PlaceId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ImportPlacesUseCaseTest {
    @Test
    fun `BR-06 없는 장소만 추가하고 이미 있는 장소는 내용이 달라도 건너뛴다`() {
        val places = FakePlaceRepository("RM-101", "RM-999")
        val result = import(places, data("RM-101", capacity = 4), data("RM-102"))

        assertEquals(listOf("RM-102"), places.added.map { it.id.value })
        assertEquals(ImportPlacesResult(listOf(PlaceId("RM-102")), emptyList(), storedCount = 3), result)
    }

    @Test
    fun `BR-07 오류가 있는 장소만 제외하고 이유를 알린다`() {
        val places = FakePlaceRepository()
        val result = import(
            places,
            data("RM-1", status = "CLOSED"),
            data("RM-2", operatingHours = OperatingHoursData("18:00", "09:00")),
            data("RM-3", capacity = 0),
            data("RM-4", maxBookingMinutes = 29),
            data("RM-5", amenities = listOf("STANDING_DESK"), operatingHours = OperatingHoursData("00:00", "24:00")),
        )

        assertEquals(listOf(1 to "RM-1", 2 to "RM-2", 3 to "RM-3", 4 to "RM-4"), result.rejections.map { it.position to it.id })
        assertEquals(4, result.rejections.map { it.reason }.toSet().size)
        assertEquals(listOf("STANDING_DESK"), places.added.single().amenities)
        assertEquals(OperatingHours(0, 1440), places.added.single().settings.operatingHours)
        assertEquals(1, result.storedCount)
    }

    @Test
    fun `BR-07 중복된 ID는 검사를 통과한 것 중 처음 것을 쓴다`() {
        val places = FakePlaceRepository()
        val result = import(
            places,
            data("RM-101", name = "오류", capacity = 0),
            data("RM-101", name = "처음"),
            data("RM-101", name = "나중"),
        )

        assertEquals(listOf("처음"), places.added.map { it.name })
        assertEquals(listOf(1, 3), result.rejections.map { it.position })
    }

    private fun import(places: FakePlaceRepository, vararg data: PlaceData): ImportPlacesResult =
        ImportPlacesUseCase(places).execute(ImportPlacesCommand(data.mapIndexed { i, it -> it.copy(position = i + 1) }))

    private fun data(
        id: String,
        name: String = "회의실",
        capacity: Int = 6,
        amenities: List<String> = emptyList(),
        operatingHours: OperatingHoursData? = null,
        maxBookingMinutes: Int? = null,
        status: String = "ACTIVE",
    ) = PlaceData(0, id, name, "본관", 3, capacity, amenities, operatingHours, maxBookingMinutes, false, status, null)
}
