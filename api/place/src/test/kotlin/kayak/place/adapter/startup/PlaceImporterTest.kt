package kayak.place.adapter.startup

import kayak.place.FakePlaceRepository
import kayak.place.application.ImportPlacesUseCase
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.writeText

class PlaceImporterTest(@param:TempDir private val folder: Path) {
    @ParameterizedTest
    @ValueSource(strings = ["[]", "[{\"id\":\"RM-101\"}]"])
    fun `BR-06 불러온 뒤 저장된 장소가 하나도 없으면 시작하지 않는다`(text: String) {
        assertThrows(IllegalStateException::class.java) { start(text, FakePlaceRepository()) }
    }

    @Test
    fun `BR-06 빈 배열이어도 저장된 장소가 있으면 시작한다`() {
        start("[]", FakePlaceRepository("RM-101"))
    }

    @Test
    fun `BR-06 전체를 읽을 수 없으면 저장된 장소가 있어도 시작하지 않는다`() {
        assertThrows(IllegalStateException::class.java) { start("[", FakePlaceRepository("RM-101")) }
    }

    private fun start(text: String, places: FakePlaceRepository) {
        val file = folder.resolve("places.json").apply { writeText(text) }
        PlaceImporter(ImportPlacesUseCase(places), file).afterSingletonsInstantiated()
    }
}
