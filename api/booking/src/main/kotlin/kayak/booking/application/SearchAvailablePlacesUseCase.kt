package kayak.booking.application

import kayak.booking.application.dto.SearchAvailablePlacesQuery
import kayak.booking.application.dto.SearchAvailablePlacesResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.BookingPeriod
import kayak.booking.domain.BookingRules
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 빈 장소 검색(UC-13). 장소 설정과 시각의 판단은 신청과 같은 도메인 코드로 한다(BR-05). */
@Service
internal class SearchAvailablePlacesUseCase(private val bookings: BookingQueryRepository, private val clock: Clock) {
    @Transactional(readOnly = true)
    fun execute(query: SearchAvailablePlacesQuery): SearchAvailablePlacesResult {
        val period = BookingPeriod.forSearch(query.startAt, query.endAt)
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        val places = bookings.findPlacesWithoutOverlap(query, period, now)
            .filter { BookingRules(it.terms, now).allowsPeriod(period) }
            .map { it.item }
        return SearchAvailablePlacesResult(places)
    }
}
