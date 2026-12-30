package kayak.booking.adapter.web

import jakarta.validation.Valid
import kayak.booking.adapter.web.dto.CancelBookingResponse
import kayak.booking.adapter.web.dto.ChangeBookingRequest
import kayak.booking.adapter.web.dto.ChangeBookingResponse
import kayak.booking.adapter.web.dto.CreateBookingRequest
import kayak.booking.adapter.web.dto.CreateBookingResponse
import kayak.booking.adapter.web.dto.ListMyBookingsRequest
import kayak.booking.adapter.web.dto.ListMyBookingsResponse
import kayak.booking.adapter.web.dto.ReturnBookingEarlyResponse
import kayak.booking.application.CancelBookingUseCase
import kayak.booking.application.ChangeBookingUseCase
import kayak.booking.application.CreateBookingUseCase
import kayak.booking.application.ListMyBookingsUseCase
import kayak.booking.application.ReturnBookingEarlyUseCase
import kayak.booking.application.dto.CancelBookingCommand
import kayak.booking.application.dto.ReturnBookingEarlyCommand
import kayak.member.domain.Actor
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/bookings")
internal class BookingController(
    private val createBookingUseCase: CreateBookingUseCase,
    private val listMyBookingsUseCase: ListMyBookingsUseCase,
    private val changeBookingUseCase: ChangeBookingUseCase,
    private val cancelBookingUseCase: CancelBookingUseCase,
    private val returnBookingEarlyUseCase: ReturnBookingEarlyUseCase,
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createBooking(actor: Actor, @Valid @RequestBody request: CreateBookingRequest): CreateBookingResponse =
        CreateBookingResponse.from(createBookingUseCase.execute(request.toCommand(actor)))

    @GetMapping("/me")
    fun listMyBookings(actor: Actor, @ModelAttribute request: ListMyBookingsRequest): ListMyBookingsResponse =
        ListMyBookingsResponse.from(listMyBookingsUseCase.execute(request.toQuery(actor)))

    @PostMapping("/{id}/change")
    fun changeBooking(
        actor: Actor,
        @PathVariable id: String,
        @Valid @RequestBody request: ChangeBookingRequest,
    ): ChangeBookingResponse =
        ChangeBookingResponse.from(changeBookingUseCase.execute(request.toCommand(actor, id)))

    @PostMapping("/{id}/cancel")
    fun cancelBooking(actor: Actor, @PathVariable id: String): CancelBookingResponse =
        CancelBookingResponse.from(cancelBookingUseCase.execute(CancelBookingCommand(actor, bookingIdOf(id))))

    @PostMapping("/{id}/return-early")
    fun returnBookingEarly(actor: Actor, @PathVariable id: String): ReturnBookingEarlyResponse =
        ReturnBookingEarlyResponse.from(returnBookingEarlyUseCase.execute(ReturnBookingEarlyCommand(actor, bookingIdOf(id))))
}
