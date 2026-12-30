package kayak.place.adapter.web

import kayak.member.domain.Actor
import kayak.place.adapter.web.dto.ChangePlaceSettingsRequest
import kayak.place.adapter.web.dto.ChangePlaceSettingsResponse
import kayak.place.adapter.web.dto.GetPlaceHistoryResponse
import kayak.place.application.ChangePlaceSettingsUseCase
import kayak.place.application.GetPlaceHistoryUseCase
import kayak.place.application.dto.GetPlaceHistoryQuery
import kayak.place.domain.PlaceId
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 관리자 기능. 역할은 유스케이스가 확인한다(api/docs/ARCHITECTURE.md 8장). */
@RestController
@RequestMapping("/api/admin/places")
internal class AdminPlaceController(
    private val changePlaceSettingsUseCase: ChangePlaceSettingsUseCase,
    private val getPlaceHistoryUseCase: GetPlaceHistoryUseCase,
) {
    @PutMapping("/{id}/settings")
    fun changePlaceSettings(
        actor: Actor,
        @PathVariable id: String,
        @RequestBody request: ChangePlaceSettingsRequest,
    ): ChangePlaceSettingsResponse =
        ChangePlaceSettingsResponse.from(changePlaceSettingsUseCase.execute(request.toCommand(actor, id)))

    @GetMapping("/{id}/history")
    fun getPlaceHistory(actor: Actor, @PathVariable id: String): GetPlaceHistoryResponse =
        GetPlaceHistoryResponse.from(getPlaceHistoryUseCase.execute(GetPlaceHistoryQuery(actor, PlaceId(id))))
}
