package kayak.booking.domain

import kayak.booking.domain.BookingErrorCode.ATTENDEE_COUNT_OUT_OF_RANGE
import kayak.booking.domain.BookingErrorCode.BOOKING_WINDOW_EXCEEDED
import kayak.booking.domain.BookingErrorCode.CONSECUTIVE_DURATION_EXCEEDED
import kayak.booking.domain.BookingErrorCode.INVALID_BOOKING_STATUS
import kayak.booking.domain.BookingErrorCode.MAX_DURATION_EXCEEDED
import kayak.booking.domain.BookingErrorCode.NOT_BOOKER
import kayak.booking.domain.BookingErrorCode.PLACE_IN_MAINTENANCE
import kayak.booking.domain.BookingErrorCode.REAPPROVAL_NOT_CONFIRMED
import kayak.booking.domain.BookingErrorCode.START_TIME_PASSED
import kayak.booking.domain.BookingFixture.BOOKER
import kayak.booking.domain.BookingFixture.NOW
import kayak.booking.domain.BookingFixture.OTHER_BOOKER
import kayak.booking.domain.BookingFixture.OTHER_PLACE
import kayak.booking.domain.BookingFixture.PLACE
import kayak.booking.domain.BookingFixture.RM_101
import kayak.booking.domain.BookingFixture.RM_102
import kayak.booking.domain.BookingFixture.RM_301
import kayak.booking.domain.BookingFixture.assertRejected
import kayak.booking.domain.BookingFixture.at
import kayak.booking.domain.BookingFixture.period
import kayak.booking.domain.BookingFixture.stored
import kayak.member.domain.Actor
import kayak.member.domain.Role
import kayak.place.domain.BookingTerms
import kayak.place.domain.PlaceId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.Instant

class BookingChangeTest {
    private val booker = Actor(BOOKER, Role.MEMBER)

    /** 말하지 않은 항목은 그대로 두고 바꾼다. */
    private fun Booking.change(
        placeId: PlaceId = this.placeId,
        time: String? = null,
        title: String = content.title,
        purpose: String = content.purpose,
        attendeeCount: Int = this.attendeeCount,
        terms: BookingTerms = RM_101,
        others: List<Booking> = emptyList(),
        reapprovalConfirmed: Boolean = false,
        actor: Actor = booker,
        now: Instant = NOW,
    ): BookingHistory? {
        val newPeriod = time?.let { period(it) } ?: period
        val change =
            BookingChange(placeId, newPeriod.startAt, newPeriod.endAt, BookingContent.of(title, purpose), attendeeCount)
        return change(actor, change, terms, others, reapprovalConfirmed, now)
    }

    @Test
    fun `BR-31 BR-40 BR-45 시간을 바꾸면 원래 종료 시각도 바뀌고 바뀐 항목만 이력에 남는다`() {
        val booking = stored(period("10:00~12:00"))

        val history = booking.change(time = "10:00~11:00")

        assertEquals(period("10:00~11:00"), booking.period)
        assertEquals(at("2027-01-05T11:00"), booking.originalEndAt)
        val expected = BookingHistory(
            booking.id, BOOKER, BookingAction.CHANGE, null,
            mapOf("endAt" to "2027-01-05T03:00:00Z"), mapOf("endAt" to "2027-01-05T02:00:00Z"), NOW,
        )
        assertEquals(expected, history)
    }

    @ParameterizedTest
    @EnumSource(names = ["PENDING", "CONFIRMED"])
    internal fun `BR-30 제목이 아닌 항목을 바꾸면 변경 후 장소의 설정으로 상태를 정한다`(status: BookingStatus) {
        val changes = listOf<Booking.(BookingTerms) -> Unit>(
            { change(placeId = OTHER_PLACE, terms = it, reapprovalConfirmed = true) },
            { change(time = "14:00~15:00", terms = it, reapprovalConfirmed = true) },
            { change(attendeeCount = 5, terms = it, reapprovalConfirmed = true) },
            { change(purpose = "새 목적", terms = it, reapprovalConfirmed = true) },
        )
        for (change in changes) {
            val toApproval = stored(period("10:00~11:00"), status = status).apply { change(RM_102) }
            assertEquals(BookingStatus.PENDING, toApproval.status)
            val toConfirmed = stored(period("10:00~11:00"), status = status).apply { change(RM_101) }
            assertEquals(BookingStatus.CONFIRMED, toConfirmed.status)
        }
    }

    @ParameterizedTest
    @EnumSource(names = ["PENDING", "CONFIRMED"])
    internal fun `BR-30 BR-38 TC-26 제목만 바꾸면 승인 필요나 점검과 관계없이 상태를 유지한다`(status: BookingStatus) {
        for (terms in listOf(RM_101, RM_102, RM_102.copy(inMaintenance = true))) {
            val booking = stored(period("10:00~11:00"), status = status)

            val history = booking.change(title = "새 제목", terms = terms)

            assertEquals(status, booking.status)
            assertEquals("새 제목", booking.content.title)
            assertEquals(mapOf("title" to "회의") to mapOf("title" to "새 제목"), history?.before to history?.after)
        }
    }

    @Test
    fun `BR-31 확정이 승인 대기로 바뀔 때만 안내 확인이 필요하다`() {
        val confirmed = stored(period("10:00~11:00"))
        assertRejected(REAPPROVAL_NOT_CONFIRMED) { confirmed.change(purpose = "새 목적", terms = RM_102) }
        assertEquals(BookingStatus.CONFIRMED to "목적", confirmed.status to confirmed.content.purpose)

        stored(period("10:00~11:00"), status = BookingStatus.PENDING).change(purpose = "새 목적", terms = RM_102)
        confirmed.change(purpose = "새 목적", terms = RM_101)
    }

    @Test
    fun `BR-31 저장할 수 있을 때만 안내 확인을 요구한다`() {
        assertRejected(ATTENDEE_COUNT_OUT_OF_RANGE) { stored(period("10:00~11:00")).change(attendeeCount = 21, terms = RM_102) }
    }

    @Test
    fun `BR-33 TC-26 TC-29 값이 모두 같으면 바꾸지 않는다`() {
        for (terms in listOf(RM_102, RM_102.copy(inMaintenance = true, capacity = 1))) {
            val booking = stored(period("10:00~11:00"))
            assertNull(booking.change(title = " 회의", purpose = "목적 \n", terms = terms))
            assertEquals(BookingStatus.CONFIRMED, booking.status)
        }
    }

    @Test
    fun `BR-38 점검 중인 장소에 두거나 옮기면 제목만 바꿀 수 있다`() {
        val maintenance = RM_101.copy(inMaintenance = true)
        val changes = listOf<Booking.() -> Unit>(
            { change(placeId = OTHER_PLACE, terms = maintenance) },
            { change(time = "14:00~15:00", terms = maintenance) },
            { change(attendeeCount = 5, title = "새 제목", terms = maintenance) },
            { change(purpose = "새 목적", terms = maintenance) },
        )
        for (change in changes) assertRejected(PLACE_IN_MAINTENANCE) { stored(period("10:00~11:00")).change() }
    }

    @Test
    fun `BR-32 바꾸지 않은 항목은 줄어든 설정으로 다시 검사하지 않는다`() {
        val reduced = RM_101.copy(maxBookingMinutes = 60, capacity = 4)
        fun booking() = stored(period("10:00~12:00"), attendeeCount = 6)

        booking().change(purpose = "새 목적", terms = reduced)
        booking().change(attendeeCount = 4, terms = reduced)
        assertRejected(ATTENDEE_COUNT_OUT_OF_RANGE) { booking().change(attendeeCount = 5, terms = reduced) }
        assertRejected(MAX_DURATION_EXCEEDED) { booking().change(time = "10:00~11:30", attendeeCount = 4, terms = reduced) }
        booking().change(time = "10:00~11:00", attendeeCount = 4, terms = reduced)
    }

    @Test
    fun `BR-20 BR-22 BR-32 TC-09 시간을 줄여도 합산과 정원을 다시 검사한다`() {
        val reduced = RM_101.copy(maxBookingMinutes = 60, capacity = 4)
        val front = stored(period("10:00~11:00"), id = 1)
        val back = stored(period("11:00~12:00"), id = 2)
        val both = listOf(front, back)

        assertRejected(CONSECUTIVE_DURATION_EXCEEDED) { back.change(time = "11:00~11:30", terms = reduced, others = both) }
        front.change(time = "10:00~10:30", terms = reduced, others = both)
        assertRejected(ATTENDEE_COUNT_OUT_OF_RANGE) {
            stored(period("10:00~11:00"), attendeeCount = 6).change(time = "14:00~15:00", terms = reduced)
        }
    }

    @Test
    fun `BR-12 BR-20 BR-21 BR-32 변경 중인 예약 자신은 검사에서 뺀다`() {
        val booking = stored(period("10:00~11:30"))

        booking.change(time = "11:30~13:00", others = listOf(stored(period("10:00~11:30"))))

        assertEquals(period("11:30~13:00"), booking.period)
    }

    @Test
    fun `BR-13 BR-14 BR-32 TC-05 변경에는 즉시 이용을 적용하지 않는다`() {
        val booking = stored(period("14:00~15:00"))

        assertRejected(START_TIME_PASSED) { booking.change(time = "10:00~11:00", now = at("2027-01-05T10:00:00")) }
        booking.change(time = "10:00~11:00", now = at("2027-01-05T09:59:59.999"))
    }

    @Test
    fun `BR-15 BR-32 장소만 바꿔도 새 장소의 예약 가능 기간을 적용한다`() {
        val booking = stored(period("2027-03-10T10:00~2027-03-10T11:00"), OTHER_PLACE)

        assertRejected(BOOKING_WINDOW_EXCEEDED) { booking.change(placeId = PLACE, terms = RM_301) }
    }

    @Test
    fun `BR-10 BR-29 BR-43 예약자가 시작 시각 전까지만 바꾸고 본인 여부를 먼저 확인한다`() {
        val onStart = at("2027-01-05T10:00:00")
        val admin = Actor(OTHER_BOOKER, Role.ADMIN)

        assertRejected(NOT_BOOKER) { stored(period("10:00~11:00")).change(title = "새 제목", actor = admin, now = onStart) }
        for (status in listOf(BookingStatus.PENDING, BookingStatus.CONFIRMED)) {
            val booking = stored(period("10:00~11:00"), status = status)
            booking.change(title = "새 제목", now = at("2027-01-05T09:59:59.999"))
            assertRejected(INVALID_BOOKING_STATUS) { booking.change(title = "또 새 제목", now = onStart) }
            assertRejected(INVALID_BOOKING_STATUS) { booking.change(now = onStart) }
        }
    }
}
