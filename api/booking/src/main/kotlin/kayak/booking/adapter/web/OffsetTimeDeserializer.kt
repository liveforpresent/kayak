package kayak.booking.adapter.web

import tools.jackson.core.JsonParser
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.deser.std.StdDeserializer
import java.time.DateTimeException
import java.time.OffsetDateTime

/**
 * 시간대가 있는 ISO 8601만 받는다. 예: `2027-01-05T10:00:00+09:00`(docs/adr/0007_TIME_STORAGE.md)
 * Jackson의 기본 변환은 숫자도 시각으로 읽는다.
 */
internal class OffsetTimeDeserializer : StdDeserializer<OffsetDateTime>(OffsetDateTime::class.java) {
    override fun deserialize(parser: JsonParser, context: DeserializationContext): OffsetDateTime {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return context.handleUnexpectedToken(OffsetDateTime::class.java, parser) as OffsetDateTime
        }
        val text = parser.string
        val time = try {
            OffsetDateTime.parse(text)
        } catch (_: DateTimeException) {
            null
        }
        // DB가 저장할 수 없는 먼 연도는 형식 오류로 본다.
        if (time != null && time.year in 1..9999) return time
        return context.handleWeirdStringValue(OffsetDateTime::class.java, text, "시간대가 있는 ISO 8601이 아니다")
            as OffsetDateTime
    }
}
