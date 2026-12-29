package kayak.place.adapter.startup

import kayak.place.application.dto.ImportPlacesCommand.PlaceData

/** [errors]는 항목이 빠졌거나 자료형이 달라 읽지 못한 장소의 설명이다. */
internal data class PlaceFileContent(val places: List<PlaceData>, val errors: List<String>)
