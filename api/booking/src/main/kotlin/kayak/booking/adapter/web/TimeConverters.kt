package kayak.booking.adapter.web

import org.springframework.core.convert.converter.Converter
import org.springframework.stereotype.Component
import java.time.DateTimeException
import java.time.LocalDate
import java.time.OffsetDateTime

/** 시간대가 있는 ISO 8601만 읽는다. DB가 저장할 수 없는 먼 연도는 형식 오류로 본다. 형식이 틀리면 null이다. */
internal fun parseOffsetTime(text: String): OffsetDateTime? = try {
    OffsetDateTime.parse(text).takeIf { it.year in 1..9999 }
} catch (_: DateTimeException) {
    null
}

/** 쿼리 파라미터의 시각. 본문은 [OffsetTimeDeserializer]가 같은 기준으로 읽는다. 빈 값은 보내지 않은 것으로 본다. */
@Component
internal class OffsetTimeConverter : Converter<String, OffsetDateTime?> {
    override fun convert(source: String): OffsetDateTime? {
        if (source.isBlank()) return null
        return requireNotNull(parseOffsetTime(source)) { "시간대가 있는 ISO 8601이 아니다" }
    }
}

/** 쿼리 파라미터의 날짜. 예: `2027-01-05`. 빈 값은 보내지 않은 것으로 본다. */
@Component
internal class DateConverter : Converter<String, LocalDate?> {
    override fun convert(source: String): LocalDate? {
        if (source.isBlank()) return null
        val date = LocalDate.parse(source)
        require(date.year in 1..9999) { "연도가 네 자리를 넘는다" }
        return date
    }
}
