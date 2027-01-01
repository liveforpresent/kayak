package kayak.booking.application

import kayak.booking.application.dto.SearchAvailableTimesQuery
import kayak.booking.application.dto.SearchAvailableTimesResult
import kayak.booking.application.port.BookingRepository
import kayak.booking.domain.BookingRules
import kayak.booking.domain.maxMinutes
import kayak.place.application.PlaceTermsService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 신청할 수 있는 시간(UC-25). 잠그지 않고 읽어 신청과 같은 도메인 코드로 판단한다(BR-48). */
@Service
internal class SearchAvailableTimesUseCase(
    private val places: PlaceTermsService,
    private val bookings: BookingRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun execute(query: SearchAvailableTimesQuery): SearchAvailableTimesResult {
        val terms = places.findForQuery(query.placeId)
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        val rules = BookingRules(terms, now)
        val periods = rules.findPeriodsStartingOn(query.date, query.durationMinutes)
        if (periods.isEmpty()) return SearchAvailableTimesResult(now, emptyList())

        // 시작 시각마다 조회하지 않도록 모든 시간의 앞뒤를 한 번에 읽는다.
        val others = bookings.findActiveNear(
            query.placeId, query.bookerId, periods.first().startAt, periods.last().endAt, terms.maxMinutes,
        )
        val times = periods
            .filter { rules.allowsAmong(others, it, query.placeId, query.bookerId) }
            .map { SearchAvailableTimesResult.Item(it.startAt, it.endAt) }
        return SearchAvailableTimesResult(now, times)
    }
}
