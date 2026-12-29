package kayak.booking.application.port

import kayak.booking.application.dto.SearchAvailablePlacesResult
import kayak.place.domain.BookingTerms

/** 장소 조건에 맞고 겹치는 예약이 없는 장소. 예약할 수 있는지는 [terms]로 더 판단해야 한다. */
internal data class PlaceCandidate(val item: SearchAvailablePlacesResult.Item, val terms: BookingTerms)
