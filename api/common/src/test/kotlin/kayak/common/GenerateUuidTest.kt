package kayak.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.uuid.Uuid

class GenerateUuidTest {
    @Test
    fun `만든 순서대로 커지는 UUIDv7을 만든다`() {
        val ids = List(1_000) { generateUuid() }

        assertEquals(setOf(7), ids.map { it.version() }.toSet())
        assertEquals(ids.distinct().sorted(), ids)
    }

    private fun Uuid.version(): Int = toLongs { mostSignificantBits, _ -> (mostSignificantBits shr 12).toInt() and 0xF }
}
