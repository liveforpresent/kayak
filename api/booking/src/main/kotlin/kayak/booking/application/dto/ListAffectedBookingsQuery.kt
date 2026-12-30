package kayak.booking.application.dto

import kayak.member.domain.Actor
import kayak.place.domain.PlaceId

internal data class ListAffectedBookingsQuery(val actor: Actor, val placeId: PlaceId, val page: Int, val size: Int)
