package kayak.booking.adapter.web

import org.springframework.core.convert.converter.Converter
import org.springframework.stereotype.Component
import java.time.LocalDate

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
