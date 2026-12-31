package kayak.place.application

import kayak.common.LimitedConcurrency
import kayak.place.application.dto.ChangePlaceSettingsCommand
import kayak.place.application.dto.ChangePlaceSettingsResult
import kayak.place.application.port.PlaceRepository
import kayak.place.domain.OperatingHours
import kayak.place.domain.Place
import kayak.place.domain.PlaceSettings
import kayak.place.domain.PlaceStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit

/** 장소 설정 변경(UC-20). 이미 있는 예약은 바꾸지 않는다(BR-09). */
@Service
internal class ChangePlaceSettingsUseCase(private val places: PlaceRepository, private val clock: Clock) {
    @LimitedConcurrency
    @Transactional
    fun execute(command: ChangePlaceSettingsCommand): ChangePlaceSettingsResult {
        command.actor.requireAdmin()
        // 처리 중인 신청, 변경, 승인이 끝난 뒤에 바꾼다(docs/adr/0003_BOOKING_CONCURRENCY.md).
        val place = places.lockById(command.placeId) ?: throw placeNotFound()
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS) // DB가 저장하는 정밀도

        place.requireSameVersion(command.expectedVersion)
        val history = place.changeSettings(command.toSettings(), command.actor.id, now) ?: return place.toResult()
        return places.update(place, history).toResult()
    }

    private fun ChangePlaceSettingsCommand.toSettings() = PlaceSettings(
        PlaceStatus.of(status),
        operatingHours?.let { OperatingHours.of(it.start, it.end) },
        maxBookingMinutes,
        capacity,
        requiresApproval,
    )

    private fun Place.toResult() = ChangePlaceSettingsResult(
        id = id,
        status = settings.status,
        operatingHours = settings.operatingHours?.let { ChangePlaceSettingsResult.Hours(it.start, it.end) },
        maxBookingMinutes = settings.maxBookingMinutes,
        capacity = settings.capacity,
        requiresApproval = settings.requiresApproval,
        version = checkNotNull(version),
    )
}
