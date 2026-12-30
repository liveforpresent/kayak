package kayak.booking.domain

import kayak.common.DomainException
import kayak.member.domain.MemberId
import kayak.place.domain.BookingTerms
import kayak.place.domain.OperatingHours
import kayak.place.domain.PlaceId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import java.time.Instant
import kotlin.uuid.Uuid

/** 규칙 문서의 예시와 같은 장소와 시각(docs/DOMAIN_RULES.md "읽는 방법"). */
internal object BookingFixture {
    val RM_101 = BookingTerms(6, OperatingHours(480, 1200), 120, requiresApproval = false, inMaintenance = false)
    val RM_102 = BookingTerms(20, OperatingHours(540, 1080), 240, requiresApproval = true, inMaintenance = false)
    val RM_202 = BookingTerms(8, OperatingHours(540, 1140), null, requiresApproval = false, inMaintenance = false)
    val RM_301 = BookingTerms(10, null, 180, requiresApproval = false, inMaintenance = false)

    val PLACE = PlaceId("RM-101")
    val OTHER_PLACE = PlaceId("RM-301")
    val BOOKER = MemberId(Uuid.fromLongs(0, 1))
    val OTHER_BOOKER = MemberId(Uuid.fromLongs(0, 2))

    /** 2027-01-04 09:00. */
    val NOW = at("2027-01-04T09:00")

    /** 한국 시간의 날짜와 시각. 예: `2027-01-05T10:00` */
    fun at(korean: String): Instant = Instant.parse("${if (korean.length == 16) "$korean:00" else korean}+09:00")

    /** `2027-01-05T10:00~2027-01-05T11:00` 또는 1월 5일의 `10:00~11:00` */
    fun period(text: String): BookingPeriod {
        val (start, end) = text.split("~").map { at(if ('T' in it) it else "2027-01-05T$it") }
        return BookingPeriod(start, end)
    }

    fun create(
        period: BookingPeriod,
        terms: BookingTerms = RM_101,
        attendeeCount: Int = 4,
        now: Instant = NOW,
        others: List<Booking> = emptyList(),
    ): Booking = Booking.create(
        BookingId(Uuid.fromLongs(0, 100)),
        PLACE,
        BOOKER,
        period,
        BookingContent.of("회의", "주간 회의"),
        attendeeCount,
        terms,
        others,
        now,
    )

    fun stored(
        period: BookingPeriod,
        placeId: PlaceId = PLACE,
        bookerId: MemberId = BOOKER,
        status: BookingStatus = BookingStatus.CONFIRMED,
        originalEndAt: Instant = period.endAt,
        id: Long = 1,
        attendeeCount: Int = 4,
    ): Booking = Booking.restore(
        BookingId(Uuid.fromLongs(0, id)),
        placeId,
        bookerId,
        period,
        originalEndAt,
        BookingContent.restore("회의", "목적"),
        attendeeCount,
        status,
        NOW,
        0,
    )

    fun assertRejected(code: BookingErrorCode, action: () -> Unit) {
        assertEquals(code, assertThrows(DomainException::class.java) { action() }.code)
    }
}
