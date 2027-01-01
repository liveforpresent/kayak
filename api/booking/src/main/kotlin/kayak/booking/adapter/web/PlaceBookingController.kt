package kayak.booking.adapter.web

import jakarta.validation.Valid
import kayak.booking.adapter.web.dto.GetPlaceScheduleRequest
import kayak.booking.adapter.web.dto.GetPlaceScheduleResponse
import kayak.booking.adapter.web.dto.SearchAvailablePlacesRequest
import kayak.booking.adapter.web.dto.SearchAvailablePlacesResponse
import kayak.booking.adapter.web.dto.SearchAvailableTimesRequest
import kayak.booking.adapter.web.dto.SearchAvailableTimesResponse
import kayak.booking.application.GetPlaceScheduleUseCase
import kayak.booking.application.SearchAvailablePlacesUseCase
import kayak.booking.application.SearchAvailableTimesUseCase
import kayak.member.domain.Actor
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 예약 현황이 필요한 장소 조회. place는 booking을 참조할 수 없어 여기에 둔다. */
@RestController
@RequestMapping("/api/places")
internal class PlaceBookingController(
    private val searchAvailablePlacesUseCase: SearchAvailablePlacesUseCase,
    private val searchAvailableTimesUseCase: SearchAvailableTimesUseCase,
    private val getPlaceScheduleUseCase: GetPlaceScheduleUseCase,
) {
    @GetMapping("/available")
    fun searchAvailablePlaces(
        @Valid @ModelAttribute request: SearchAvailablePlacesRequest,
    ): SearchAvailablePlacesResponse =
        SearchAvailablePlacesResponse.from(searchAvailablePlacesUseCase.execute(request.toQuery()))

    @GetMapping("/{id}/available-times")
    fun searchAvailableTimes(
        actor: Actor,
        @PathVariable id: String,
        @ModelAttribute request: SearchAvailableTimesRequest,
    ): SearchAvailableTimesResponse =
        SearchAvailableTimesResponse.from(searchAvailableTimesUseCase.execute(request.toQuery(actor, id)))

    @GetMapping("/{id}/schedule")
    fun getPlaceSchedule(
        actor: Actor,
        @PathVariable id: String,
        @ModelAttribute request: GetPlaceScheduleRequest,
    ): GetPlaceScheduleResponse =
        GetPlaceScheduleResponse.from(getPlaceScheduleUseCase.execute(request.toQuery(actor, id)))
}
