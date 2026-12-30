import assert from 'node:assert/strict';
import test from 'node:test';
import { bookingRequest } from '../public/booking-form.js';
import { outcomeOf, placeFacts, savedMessage, statusLabel } from '../public/labels.js';

test('입력한 값을 API가 받는 자료형으로 바꾼다', () => {
  const values = {
    placeId: 'RM-102',
    period: { startDate: '2027-01-05', startTime: '10:00', endDate: '2027-01-05', endTime: '24:00' },
    attendeeCount: '6', title: '회의', purpose: '주간 회의',
  };
  assert.deepEqual(bookingRequest(values), {
    placeId: 'RM-102', startAt: '2027-01-05T10:00:00+09:00', endAt: '2027-01-06T00:00:00+09:00',
    attendeeCount: 6, title: '회의', purpose: '주간 회의',
  });
});

test('BR-40 BR-45 예약이 끝난 이유와 관리자의 사유를 보여준다', () => {
  const outcome = (status, reason = null, earlyEnd = null) => outcomeOf({ status, reason, earlyEnd });
  assert.equal(outcome('REJECTED', '행사'), '관리자가 거절했습니다. 사유: 행사');
  assert.equal(outcome('CANCELLED', '점검'), '관리자가 취소했습니다. 사유: 점검');
  assert.equal(outcome('CANCELLED'), '본인이 취소했습니다.');
  assert.equal(outcome('ENDED', '점검', 'END_EARLY'), '관리자가 조기 종료했습니다. 사유: 점검');
  assert.equal(outcome('IN_USE', null, 'RETURN_EARLY'), '조기 반납했습니다.');
  assert.match(outcome('EXPIRED'), /만료/);
  assert.equal(outcome('CONFIRMED'), null);
});

test('BR-39 모든 상태에 이름이 있다', () => {
  for (const status of ['PENDING', 'CONFIRMED', 'IN_USE', 'ENDED', 'REJECTED', 'CANCELLED', 'EXPIRED']) {
    assert.notEqual(statusLabel(status), status);
  }
});

test('BR-23 BR-31 저장한 뒤 승인 대기인지 확정인지 알린다', () => {
  assert.equal(savedMessage('변경', 'PENDING'), '변경했습니다. 관리자가 승인하면 확정됩니다.');
  assert.equal(savedMessage('신청', 'CONFIRMED'), '신청했습니다. 예약이 확정됐습니다.');
});

test('BR-05 운영시간과 최대 시간이 없으면 24시간과 제한 없음으로 보여준다', () => {
  const place = { building: '별관', floor: 2, capacity: 10, operatingHours: null, maxBookingMinutes: null, requiresApproval: false, amenities: ['MONITOR'] };
  assert.deepEqual(placeFacts(place), ['별관 2층', '정원 10명', '24시간 운영', '시간 제한 없음', '바로 확정', 'MONITOR']);
  const limited = { ...place, operatingHours: { start: '08:00', end: '20:00' }, maxBookingMinutes: 120, requiresApproval: true };
  assert.deepEqual(placeFacts(limited).slice(2, 5), ['운영 08:00~20:00', '최대 120분', '승인 필요']);
});
