package kayak.booking.application

import kayak.booking.application.dto.ListAffectedBookingsQuery
import kayak.booking.application.dto.ListAffectedBookingsResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.BookingPage
import kayak.place.application.PlaceExistenceService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 점검 영향 예약(UC-19). 점검 중이 아니어도 조회할 수 있다(BR-47). */
@Service
internal class ListAffectedBookingsUseCase(
    private val places: PlaceExistenceService,
    private val bookings: BookingQueryRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun execute(query: ListAffectedBookingsQuery): ListAffectedBookingsResult {
        val page = BookingPage(query.page, query.size)
        query.actor.requireAdmin()
        places.requireExists(query.placeId)
        // 초 미만을 버리지 않으면 DB로 보낼 때 반올림되어 종료 시각이 지난 것으로 볼 수 있다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        return bookings.listUnfinishedByPlace(query.placeId, query.actor.id, page, now)
    }
}
