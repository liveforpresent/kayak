import { el, field, options } from './dom.js';
import { addDays, daysBetween, timeOptions, toIso } from './time.js';

/** 시작과 종료를 고르는 칸. 시작 날짜를 옮기면 종료 날짜도 같은 간격으로 옮긴다. */
export function periodFields(initial) {
  const startDate = el('input', { type: 'date', required: true });
  const startTime = el('select', {}, options(timeOptions().map((time) => [time])));
  const endDate = el('input', { type: 'date', required: true });
  const endTime = el('select', {}, options(timeOptions({ includeMidnightEnd: true }).map((time) => [time])));
  let previousStart;
  const set = (period) => {
    startDate.value = previousStart = period.startDate;
    startTime.value = period.startTime;
    endDate.value = period.endDate;
    endTime.value = period.endTime;
  };
  startDate.addEventListener('change', () => {
    if (!startDate.value) return;
    if (endDate.value) endDate.value = addDays(startDate.value, daysBetween(previousStart, endDate.value));
    previousStart = startDate.value;
  });
  set(initial);
  return {
    elements: [field('시작 날짜', startDate), field('시작 시각', startTime), field('종료 날짜', endDate), field('종료 시각', endTime)],
    set,
    value: () => ({ startDate: startDate.value, startTime: startTime.value, endDate: endDate.value, endTime: endTime.value }),
  };
}

/** 신청과 변경에 함께 쓰는 입력 칸. [places]가 있으면 장소도 고른다. 값이 규칙에 맞는지는 API가 검사한다. */
export function bookingFields({ places, values }) {
  const place = places && el('select', {}, options(places.map(({ id, name }) => [id, `${name} (${id})`])));
  const period = periodFields(values.period);
  const attendeeCount = el('input', { type: 'number', step: '1', required: true });
  const title = el('input', { type: 'text', required: true });
  const purpose = el('textarea', { rows: 2, required: true });
  const set = (next) => {
    if (place) place.value = next.placeId;
    period.set(next.period);
    attendeeCount.value = next.attendeeCount;
    title.value = next.title;
    purpose.value = next.purpose;
  };
  set(values);
  return {
    element: el('div', { className: 'fields' },
      place && field('장소', place), period.elements, field('인원', attendeeCount), field('제목', title), field('목적', purpose)),
    set,
    value: () => ({
      placeId: place ? place.value : values.placeId,
      period: period.value(),
      attendeeCount: attendeeCount.value,
      title: title.value,
      purpose: purpose.value,
    }),
  };
}

/** 입력한 값을 신청 요청으로 바꾼다. */
export function bookingRequest({ placeId, period, attendeeCount, title, purpose }) {
  return {
    placeId,
    startAt: toIso(period.startDate, period.startTime),
    endAt: toIso(period.endDate, period.endTime),
    title,
    purpose,
    attendeeCount: Number(attendeeCount),
  };
}
