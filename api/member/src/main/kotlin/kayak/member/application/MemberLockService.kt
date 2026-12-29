package kayak.member.application

import kayak.member.application.port.MemberRepository
import kayak.member.domain.MemberId
import org.springframework.stereotype.Service

/** 예약이 쓰는 예약자 잠금. 한 사람의 신청과 변경을 차례로 처리하게 한다(docs/adr/0003_BOOKING_CONCURRENCY.md). */
@Service
class MemberLockService internal constructor(private val members: MemberRepository) {
    /** 호출한 쪽의 트랜잭션이 끝날 때까지 잠근다. 장소와 예약보다 먼저 부른다. */
    fun lockForBooking(id: MemberId) = check(members.lockById(id)) { "없는 계정: ${id.value}" }
}
