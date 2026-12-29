package kayak.place.adapter.startup

import kayak.place.application.dto.ImportPlacesCommand.OperatingHoursData
import kayak.place.application.dto.ImportPlacesCommand.PlaceData
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.writeText

class PlaceFileReaderTest(@param:TempDir private val folder: Path) {
    @Test
    fun `BR-07 모든 항목을 읽고 null은 허용한 항목에서만 받는다`() {
        val content = read("[${place()}, ${place("operatingHours" to "null", "maxBookingMinutes" to "null", "note" to "null")}]")

        val hours = OperatingHoursData("08:00", "20:00")
        val first = PlaceData(1, "RM-101", "회의실", "본관", 3, 6, listOf("MONITOR"), hours, 120, true, "ACTIVE", "메모")
        val second = first.copy(position = 2, operatingHours = null, maxBookingMinutes = null, note = null)
        assertEquals(PlaceFileContent(listOf(first, second), emptyList()), content)
    }

    @ParameterizedTest
    @ValueSource(
        strings = ["id", "name", "building", "floor", "capacity", "amenities", "operatingHours", "maxBookingMinutes", "requiresApproval", "status", "note"],
    )
    fun `BR-07 항목이 없으면 그 장소만 제외한다`(field: String) = assertOnlyFirstRejected(place(field to null), field)

    @ParameterizedTest
    @ValueSource(strings = ["id", "name", "building", "floor", "capacity", "amenities", "requiresApproval", "status"])
    fun `BR-07 필수 항목이 null이면 그 장소만 제외한다`(field: String) = assertOnlyFirstRejected(place(field to "null"), field)

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "capacity|\"여섯\"", "capacity|\"6\"", "capacity|6.5", "capacity|99999999999", "floor|true", "id|101", "name|[]",
            "amenities|\"MONITOR\"", "amenities|[1]", "amenities|[null]", "operatingHours|\"08:00\"",
            "operatingHours|{\"start\":\"08:00\"}", "operatingHours|{\"start\":\"08:00\",\"end\":null}",
            "operatingHours|{\"start\":8,\"end\":\"20:00\"}", "maxBookingMinutes|\"120\"", "requiresApproval|\"false\"",
            "requiresApproval|0", "status|1", "note|1",
        ],
    )
    fun `BR-07 자료형이 다르면 그 장소만 제외한다`(field: String, value: String) =
        assertOnlyFirstRejected(place(field to value), field)

    @ParameterizedTest
    @ValueSource(strings = ["null", "1", "\"RM-101\"", "[]"])
    fun `BR-07 객체가 아닌 항목은 그 항목만 제외한다`(item: String) = assertOnlyFirstRejected(item, "")

    @ParameterizedTest
    @ValueSource(strings = ["", "[", "[{]", "{}", "null", "[] []", "[{\"id\": \"RM-101\"]"])
    fun `BR-06 전체를 읽을 수 없으면 원인과 함께 실패한다`(text: String) {
        val exception = assertThrows(IllegalStateException::class.java) { read(text) }
        assertTrue("places.json" in exception.message.orEmpty()) { exception.message }
    }

    @Test
    fun `BR-06 파일이 없으면 원인과 함께 실패한다`() {
        val exception = assertThrows(IllegalStateException::class.java) { PlaceFileReader.read(folder.resolve("none.json")) }
        assertTrue("none.json" in exception.message.orEmpty()) { exception.message }
    }

    @Test
    fun `BR-06 BOM이 붙은 파일도 읽는다`() {
        assertEquals(listOf("RM-101"), read("\uFEFF[${place()}]").places.map { it.id })
    }

    private fun assertOnlyFirstRejected(item: String, reason: String) {
        val content = read("[$item, ${place("id" to "\"RM-102\"")}]")

        assertEquals(listOf("RM-102"), content.places.map { it.id })
        assertEquals(1, content.errors.size)
        assertTrue(reason in content.errors.single() && "1번째" in content.errors.single()) { content.errors.single() }
    }

    private fun read(text: String): PlaceFileContent =
        PlaceFileReader.read(folder.resolve("places.json").apply { writeText(text) })

    /** [changes]의 값이 null이면 항목을 뺀다. */
    private fun place(vararg changes: Pair<String, String?>): String {
        val fields = linkedMapOf<String, String?>(
            "id" to "\"RM-101\"", "name" to "\"회의실\"", "building" to "\"본관\"", "floor" to "3", "capacity" to "6",
            "amenities" to "[\"MONITOR\"]", "operatingHours" to "{\"start\":\"08:00\",\"end\":\"20:00\"}",
            "maxBookingMinutes" to "120", "requiresApproval" to "true", "status" to "\"ACTIVE\"", "note" to "\"메모\"",
        ) + changes
        return fields.filterValues { it != null }.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
    }
}
