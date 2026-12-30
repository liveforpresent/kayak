package kayak.booking.adapter.web

import kayak.booking.adapter.web.dto.ApproveBookingRequest
import kayak.booking.adapter.web.dto.ApproveBookingResponse
import kayak.booking.adapter.web.dto.CancelBookingByAdminRequest
import kayak.booking.adapter.web.dto.CancelBookingByAdminResponse
import kayak.booking.adapter.web.dto.EndBookingEarlyRequest
import kayak.booking.adapter.web.dto.EndBookingEarlyResponse
import kayak.booking.adapter.web.dto.ListPendingBookingsRequest
import kayak.booking.adapter.web.dto.ListPendingBookingsResponse
import kayak.booking.adapter.web.dto.RejectBookingRequest
import kayak.booking.adapter.web.dto.RejectBookingResponse
import kayak.booking.application.ApproveBookingUseCase
import kayak.booking.application.CancelBookingByAdminUseCase
import kayak.booking.application.EndBookingEarlyUseCase
import kayak.booking.application.ListPendingBookingsUseCase
import kayak.booking.application.RejectBookingUseCase
import kayak.member.domain.Actor
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 관리자 기능. 역할은 유스케이스가 확인한다(api/docs/ARCHITECTURE.md 8장). */
@RestController
@RequestMapping("/api/admin/bookings")
internal class AdminBookingController(
    private val listPendingBookingsUseCase: ListPendingBookingsUseCase,
    private val approveBookingUseCase: ApproveBookingUseCase,
    private val rejectBookingUseCase: RejectBookingUseCase,
    private val cancelBookingByAdminUseCase: CancelBookingByAdminUseCase,
    private val endBookingEarlyUseCase: EndBookingEarlyUseCase,
) {
    @GetMapping("/pending")
    fun listPendingBookings(
        actor: Actor,
        @ModelAttribute request: ListPendingBookingsRequest,
    ): ListPendingBookingsResponse =
        ListPendingBookingsResponse.from(listPendingBookingsUseCase.execute(request.toQuery(actor)))

    @PostMapping("/{id}/approve")
    fun approveBooking(
        actor: Actor,
        @PathVariable id: String,
        @RequestBody request: ApproveBookingRequest,
    ): ApproveBookingResponse =
        ApproveBookingResponse.from(approveBookingUseCase.execute(request.toCommand(actor, id)))

    @PostMapping("/{id}/reject")
    fun rejectBooking(
        actor: Actor,
        @PathVariable id: String,
        @RequestBody request: RejectBookingRequest,
    ): RejectBookingResponse =
        RejectBookingResponse.from(rejectBookingUseCase.execute(request.toCommand(actor, id)))

    @PostMapping("/{id}/cancel")
    fun cancelBookingByAdmin(
        actor: Actor,
        @PathVariable id: String,
        @RequestBody request: CancelBookingByAdminRequest,
    ): CancelBookingByAdminResponse =
        CancelBookingByAdminResponse.from(cancelBookingByAdminUseCase.execute(request.toCommand(actor, id)))

    @PostMapping("/{id}/end-early")
    fun endBookingEarly(
        actor: Actor,
        @PathVariable id: String,
        @RequestBody request: EndBookingEarlyRequest,
    ): EndBookingEarlyResponse =
        EndBookingEarlyResponse.from(endBookingEarlyUseCase.execute(request.toCommand(actor, id)))
}
