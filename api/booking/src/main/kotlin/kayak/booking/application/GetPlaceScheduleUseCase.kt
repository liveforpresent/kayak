package kayak.booking.application

import kayak.booking.application.dto.GetPlaceScheduleQuery
import kayak.booking.application.dto.GetPlaceScheduleResult
import kayak.booking.application.port.BookingQueryRepository
import kayak.booking.domain.SchedulePeriod
import kayak.booking.domain.requireAdmin
import kayak.place.application.PlaceExistenceService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 장소 일정(UC-14). 역할에 따라 보이는 예약과 내용이 다르다(BR-04, BR-44). */
@Service
internal class GetPlaceScheduleUseCase(
    private val places: PlaceExistenceService,
    private val bookings: BookingQueryRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun execute(query: GetPlaceScheduleQuery): GetPlaceScheduleResult {
        SchedulePeriod.requireValidInput(query.startDate, query.endDate)
        if (query.includeInactive) query.actor.requireAdmin()
        places.requireExists(query.placeId)

        // 초 미만을 버리지 않으면 DB로 보낼 때 반올림되어 종료 시각이 지난 것으로 볼 수 있다(BR-10).
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        val period = SchedulePeriod.of(query.startDate, query.endDate, now)
        val items = bookings.listByPlace(query.placeId, period, query.actor, query.includeInactive, now)
        return GetPlaceScheduleResult(period.startDate, period.endDate, items)
    }
}
