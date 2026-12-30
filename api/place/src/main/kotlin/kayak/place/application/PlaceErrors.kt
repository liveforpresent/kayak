package kayak.place.application

import kayak.common.DomainException
import kayak.place.domain.PlaceErrorCode

internal fun placeNotFound() = DomainException(PlaceErrorCode.PLACE_NOT_FOUND, "없는 장소입니다.")
