package kayak.bootstrap.place

import kayak.bootstrap.IntegrationTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.simple.JdbcClient

@IntegrationTest
class PlaceImportTest(
    // place 모듈의 internal 클래스라 이름으로 받는다.
    @Qualifier("placeImporter") private val placeImporter: SmartInitializingSingleton,
    private val jdbc: JdbcClient,
) {
    @AfterEach
    fun restorePlaces() {
        jdbc.sql("DELETE FROM place").update()
        placeImporter.afterSingletonsInstantiated()
    }

    @Test
    fun `BR-06 다시 시작하면 없는 장소만 추가하고 있는 장소는 바꾸거나 지우지 않는다`() {
        jdbc.sql("UPDATE place SET capacity = 4 WHERE id = 'RM-101'").update()
        jdbc.sql("UPDATE place SET id = 'RM-999' WHERE id = 'RM-301'").update()
        val before = places()

        placeImporter.afterSingletonsInstantiated()
        val after = places()

        assertEquals(setOf("RM-101", "RM-102", "RM-201", "RM-202", "RM-301", "RM-999"), after.keys)
        assertEquals(before, after - "RM-301")
    }

    @Test
    fun `BR-06 추가하다 실패하면 장소를 하나도 남기지 않는다`() {
        jdbc.sql("DELETE FROM place").update()
        // RM-201은 세 번째로 추가된다.
        jdbc.sql("ALTER TABLE place ADD CONSTRAINT reject_rm_201 CHECK (id <> 'RM-201')").update()
        try {
            assertThrows(DataIntegrityViolationException::class.java) { placeImporter.afterSingletonsInstantiated() }
            assertEquals(emptySet<String>(), places().keys)
        } finally {
            jdbc.sql("ALTER TABLE place DROP CONSTRAINT reject_rm_201").update()
        }
    }

    @ParameterizedTest
    @CsvSource("NULL, NULL", "0, 1440")
    fun `BR-07 TC-20 올바른 운영시간은 저장된다`(open: String, close: String) {
        assertEquals(1, update("open_minute = $open, close_minute = $close"))
    }

    @ParameterizedTest
    @CsvSource("NULL, 1080", "540, NULL", "540, 540", "1080, 540", "-1, 540", "540, 1441")
    fun `BR-07 TC-20 잘못된 운영시간은 DB가 거절한다`(open: String, close: String) {
        assertRejected("open_minute = $open, close_minute = $close")
    }

    @ParameterizedTest
    @CsvSource("capacity = 0", "max_booking_minutes = 29", "status = 'CLOSED'")
    fun `BR-07 기준을 어긴 설정값은 DB가 거절한다`(change: String) = assertRejected(change)

    private fun assertRejected(change: String) {
        assertThrows(DataIntegrityViolationException::class.java) { update(change) }
    }

    private fun update(change: String): Int = jdbc.sql("UPDATE place SET $change WHERE id = 'RM-101'").update()

    private fun places(): Map<String, Map<String, Any?>> =
        jdbc.sql("SELECT *, amenities::text AS amenities_text FROM place").query().listOfRows()
            .associate { row -> row.getValue("id").toString() to row - "amenities" }
}
