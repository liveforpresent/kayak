package kayak.place.application

import kayak.common.DomainException
import kayak.place.application.dto.ImportPlacesCommand
import kayak.place.application.dto.ImportPlacesCommand.PlaceData
import kayak.place.application.dto.ImportPlacesResult
import kayak.place.application.dto.ImportPlacesResult.Rejection
import kayak.place.application.port.PlaceRepository
import kayak.place.domain.OperatingHours
import kayak.place.domain.Place
import kayak.place.domain.PlaceId
import kayak.place.domain.PlaceSettings
import kayak.place.domain.PlaceStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 검사를 통과한 장소 가운데 아직 없는 장소만 추가한다(UC-23, BR-06, BR-07). */
@Service
internal class ImportPlacesUseCase(private val places: PlaceRepository) {
    @Transactional
    fun execute(command: ImportPlacesCommand): ImportPlacesResult {
        val storedIds = places.findAllIds()
        val validPlaces = linkedMapOf<PlaceId, Place>()
        val rejections = mutableListOf<Rejection>()
        for (data in command.places) {
            try {
                val place = data.toPlace()
                if (validPlaces.putIfAbsent(place.id, place) != null) rejections += data.reject("앞에 같은 ID의 장소가 있습니다.")
            } catch (exception: DomainException) {
                rejections += data.reject(exception.message)
            }
        }
        val newPlaces = validPlaces.values.filter { it.id !in storedIds }
        newPlaces.forEach { places.add(it) }
        return ImportPlacesResult(newPlaces.map { it.id }, rejections, storedIds.size + newPlaces.size)
    }

    private fun PlaceData.toPlace() = Place(
        PlaceId(id),
        name,
        building,
        floor,
        amenities,
        PlaceSettings(
            PlaceStatus.of(status),
            operatingHours?.let { OperatingHours.of(it.start, it.end) },
            maxBookingMinutes,
            capacity,
            requiresApproval,
        ),
        note,
    )

    private fun PlaceData.reject(reason: String) = Rejection(position, id, reason)
}
