package kayak.place.adapter.web

import jakarta.validation.Valid
import kayak.member.domain.Actor
import kayak.place.adapter.web.dto.SearchPlacesRequest
import kayak.place.adapter.web.dto.SearchPlacesResponse
import kayak.place.application.SearchPlacesUseCase
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/places")
internal class PlaceController(private val searchPlacesUseCase: SearchPlacesUseCase) {
    @GetMapping
    fun searchPlaces(actor: Actor, @Valid @ModelAttribute request: SearchPlacesRequest): SearchPlacesResponse =
        SearchPlacesResponse.from(searchPlacesUseCase.execute(request.toQuery(actor)))
}
