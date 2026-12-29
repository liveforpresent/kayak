package kayak.booking.adapter.web.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import kayak.booking.adapter.web.OffsetTimeDeserializer
import kayak.booking.application.dto.CreateBookingCommand
import kayak.member.domain.Actor
import kayak.place.domain.PlaceId
import tools.jackson.databind.annotation.JsonDeserialize
import java.time.OffsetDateTime

/** 제목과 목적의 필수 여부와 길이는 도메인이 검사한다(BR-23). */
internal data class CreateBookingRequest(
    // PostgreSQL의 text에는 NUL 문자를 넣을 수 없다.
    @field:NotBlank
    @field:Pattern(regexp = "[^\\x00]*")
    val placeId: String,
    @param:JsonDeserialize(using = OffsetTimeDeserializer::class)
    val startAt: OffsetDateTime,
    @param:JsonDeserialize(using = OffsetTimeDeserializer::class)
    val endAt: OffsetDateTime,
    val title: String,
    val purpose: String,
    val attendeeCount: Int,
) {
    fun toCommand(actor: Actor): CreateBookingCommand = CreateBookingCommand(
        actor.id,
        PlaceId(placeId),
        startAt.toInstant(),
        endAt.toInstant(),
        title,
        purpose,
        attendeeCount,
    )
}
