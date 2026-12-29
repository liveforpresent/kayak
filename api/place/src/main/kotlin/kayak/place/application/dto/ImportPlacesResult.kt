package kayak.place.application.dto

import kayak.place.domain.PlaceId

/** [storedCount]는 불러온 뒤 저장되어 있는 전체 장소의 수다. */
internal data class ImportPlacesResult(
    val addedIds: List<PlaceId>,
    val rejections: List<Rejection>,
    val storedCount: Int,
) {
    data class Rejection(val position: Int, val id: String, val reason: String)
}
