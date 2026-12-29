package kayak.place.adapter.startup

import kayak.place.application.dto.ImportPlacesCommand.OperatingHoursData
import kayak.place.application.dto.ImportPlacesCommand.PlaceData
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * 장소 JSON을 읽는다. 전체를 읽을 수 없으면 실패하고, 장소 하나가 잘못됐으면 그 장소만 뺀다(BR-06, BR-07).
 * 객체로 바로 바꾸면 `"6"`을 6으로 읽고 장소 하나의 오류로 전체가 실패하므로 항목마다 자료형을 확인한다.
 */
internal object PlaceFileReader {
    private val json = JsonMapper()

    fun read(file: Path): PlaceFileContent {
        val root = try {
            // 문자열이 아니라 바이트로 넘겨야 Windows 편집기가 붙이는 BOM을 Jackson이 건너뛴다.
            json.readTree(Files.readAllBytes(file))
        } catch (exception: IOException) {
            throw IllegalStateException("장소 파일을 열 수 없습니다: $file", exception)
        } catch (exception: JacksonException) {
            throw IllegalStateException("장소 파일의 JSON 형식이 잘못됐습니다: $file", exception)
        }
        check(root.isArray) { "장소 파일의 최상위는 배열이어야 합니다: $file" }

        val places = mutableListOf<PlaceData>()
        val errors = mutableListOf<String>()
        root.values().forEachIndexed { index, node ->
            try {
                places += node.toPlaceData(index + 1)
            } catch (exception: InvalidFieldException) {
                val id = node.get("id")?.takeIf { it.isString }?.stringValue()
                errors += "${index + 1}번째 장소(ID: ${id ?: "알 수 없음"}): ${exception.message}"
            }
        }
        return PlaceFileContent(places, errors)
    }

    private fun JsonNode.toPlaceData(position: Int): PlaceData {
        if (!isObject) throw InvalidFieldException("객체가 아닙니다.")
        return PlaceData(
            position = position,
            id = string("id"),
            name = string("name"),
            building = string("building"),
            floor = int("floor"),
            capacity = int("capacity"),
            amenities = field("amenities").let { array ->
                if (!array.isArray || array.values().any { !it.isString }) throw wrongType("amenities")
                array.values().map { it.stringValue() }
            },
            operatingHours = nullable("operatingHours") {
                val hours = field("operatingHours")
                if (!hours.isObject) throw wrongType("operatingHours")
                OperatingHoursData(hours.string("start", "operatingHours.start"), hours.string("end", "operatingHours.end"))
            },
            maxBookingMinutes = nullable("maxBookingMinutes") { int("maxBookingMinutes") },
            requiresApproval = field("requiresApproval").let {
                if (!it.isBoolean) throw wrongType("requiresApproval")
                it.booleanValue()
            },
            status = string("status"),
            note = nullable("note") { string("note") },
        )
    }

    private fun JsonNode.field(name: String, label: String = name): JsonNode =
        get(name) ?: throw InvalidFieldException("$label 항목이 없습니다.")

    private fun <T> JsonNode.nullable(name: String, read: () -> T): T? = if (field(name).isNull) null else read()

    private fun JsonNode.string(name: String, label: String = name): String {
        val value = field(name, label)
        return if (value.isString) value.stringValue() else throw wrongType(label)
    }

    private fun JsonNode.int(name: String): Int {
        val value = field(name)
        return if (value.isIntegralNumber && value.canConvertToInt()) value.intValue() else throw wrongType(name)
    }

    private fun wrongType(label: String) = InvalidFieldException("$label 항목의 자료형이 다릅니다.")

    private class InvalidFieldException(message: String) : RuntimeException(message)
}
