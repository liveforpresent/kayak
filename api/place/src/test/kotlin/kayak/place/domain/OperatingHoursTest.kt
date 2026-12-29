package kayak.place.domain

import kayak.common.DomainException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class OperatingHoursTest {
    @ParameterizedTest
    @CsvSource("08:00, 20:00, 480, 1200", "00:00, 24:00, 0, 1440", "23:59, 24:00, 1439, 1440", "08:15, 20:45, 495, 1245")
    fun `BR-07 운영시간을 자정부터의 분으로 읽는다`(start: String, end: String, openMinute: Int, closeMinute: Int) {
        assertEquals(OperatingHours(openMinute, closeMinute), OperatingHours.of(start, end))
    }

    @ParameterizedTest
    @CsvSource("18:00, 09:00", "09:00, 09:00", "00:00, 00:00", "24:00, 24:00")
    fun `BR-07 종료가 시작보다 늦지 않은 운영시간은 거절한다`(start: String, end: String) {
        assertRejected(start, end)
    }

    @ParameterizedTest
    @CsvSource("09:00, 00:00")
    fun `BR-07 TC-07 자정에 끝나는 운영시간을 24시로 고쳐 읽지 않는다`(start: String, end: String) {
        assertRejected(start, end)
    }

    @ParameterizedTest
    @CsvSource(
        "9:00, 18:00", "09:00, 18", "0900, 1800", "09:00:00, 18:00:00", "09:00, 18:60", "09:00, 24:01", "09:00, 25:00",
        "-1:00, 18:00", "'', 18:00", "' 09:00', 18:00", "오전 9시, 18:00", "０９:００, 18:00",
    )
    fun `BR-07 시각 형식이 잘못된 운영시간은 거절한다`(start: String, end: String) {
        assertRejected(start, end)
    }

    private fun assertRejected(start: String, end: String) {
        val exception = assertThrows(DomainException::class.java) { OperatingHours.of(start, end) }
        assertEquals("INVALID_PLACE_SETTINGS", exception.code.name)
    }
}
