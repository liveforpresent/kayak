const STATUSES = {
  PENDING: '승인 대기',
  CONFIRMED: '확정',
  IN_USE: '이용 중',
  ENDED: '종료',
  REJECTED: '거절됨',
  CANCELLED: '취소됨',
  EXPIRED: '만료됨',
};

export const statusLabel = (status) => STATUSES[status] ?? status;

/** 예약이 끝난 이유(BR-40, BR-45). 취소된 예약에 사유가 있으면 관리자가 취소한 것이다. */
export function outcomeOf({ status, reason, earlyEnd }) {
  if (status === 'REJECTED') return `관리자가 거절했습니다. 사유: ${reason}`;
  if (status === 'CANCELLED') return reason ? `관리자가 취소했습니다. 사유: ${reason}` : '본인이 취소했습니다.';
  if (status === 'EXPIRED') return '승인되지 않은 채 시작 시각이 지나 만료됐습니다.';
  if (earlyEnd === 'END_EARLY') return `관리자가 조기 종료했습니다. 사유: ${reason}`;
  if (earlyEnd === 'RETURN_EARLY') return '조기 반납했습니다.';
  return null;
}

/** 신청하거나 변경한 결과. 상태는 API가 정한다. */
export function savedMessage(action, status) {
  return status === 'PENDING' ? `${action}했습니다. 관리자가 승인하면 확정됩니다.` : `${action}했습니다. 예약이 확정됐습니다.`;
}

export function placeFacts(place) {
  const { operatingHours: hours, maxBookingMinutes: minutes } = place;
  return [
    `${place.building} ${place.floor}층`,
    `정원 ${place.capacity}명`,
    hours ? `운영 ${hours.start}~${hours.end}` : '24시간 운영',
    minutes ? `최대 ${minutes}분` : '시간 제한 없음',
    place.requiresApproval ? '승인 필요' : '바로 확정',
    ...place.amenities,
  ];
}
