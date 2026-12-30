package kayak.booking.adapter.web

import kayak.booking.adapter.web.dto.ListAffectedBookingsRequest
import kayak.booking.adapter.web.dto.ListAffectedBookingsResponse
import kayak.booking.application.ListAffectedBookingsUseCase
import kayak.member.domain.Actor
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 장소 운영에 필요한 예약 조회. place는 booking을 참조할 수 없어 여기에 둔다. 역할은 유스케이스가 확인한다. */
@RestController
@RequestMapping("/api/admin/places")
internal class AdminPlaceBookingController(private val listAffectedBookingsUseCase: ListAffectedBookingsUseCase) {
    @GetMapping("/{id}/affected-bookings")
    fun listAffectedBookings(
        actor: Actor,
        @PathVariable id: String,
        @ModelAttribute request: ListAffectedBookingsRequest,
    ): ListAffectedBookingsResponse =
        ListAffectedBookingsResponse.from(listAffectedBookingsUseCase.execute(request.toQuery(actor, id)))
}
