package kayak.booking.adapter.web

import jakarta.validation.Valid
import kayak.booking.adapter.web.dto.CreateBookingRequest
import kayak.booking.adapter.web.dto.CreateBookingResponse
import kayak.booking.application.CreateBookingUseCase
import kayak.member.domain.Actor
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/bookings")
internal class BookingController(private val createBookingUseCase: CreateBookingUseCase) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createBooking(actor: Actor, @Valid @RequestBody request: CreateBookingRequest): CreateBookingResponse =
        CreateBookingResponse.from(createBookingUseCase.execute(request.toCommand(actor)))
}
