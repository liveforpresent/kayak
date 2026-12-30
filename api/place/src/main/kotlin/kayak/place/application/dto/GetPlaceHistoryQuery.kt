package kayak.place.application.dto

import kayak.member.domain.Actor
import kayak.place.domain.PlaceId

internal data class GetPlaceHistoryQuery(val actor: Actor, val placeId: PlaceId)
