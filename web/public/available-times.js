import { get } from './api.js';
import { button, el, latestOnly, messageBox } from './dom.js';
import { formatAvailableTime, formatDate, minutesOf, periodOf, timeOf } from './time.js';

/** 장소 하나에서 신청할 수 있는 시간(BR-48). 시간을 고르면 [onPick]에 입력 칸의 값으로 넘긴다. */
export function availableTimes(placeId, onPick) {
  const message = messageBox();
  const times = el('div', { className: 'checks' });
  const latest = latestOnly();

  /** [period]의 시작 날짜와 길이로 찾는다. */
  async function show(period) {
    const date = period.startDate;
    const durationMinutes = minutesOf(period);
    const { stale, result, error } = await latest(() =>
      get(`/api/places/${encodeURIComponent(placeId)}/available-times`, { date, durationMinutes }));
    if (stale) return;
    times.replaceChildren();
    if (error) {
      message.error(error.message);
      return;
    }
    const condition = `${formatDate(date)}에 시작하는 ${durationMinutes}분 · ${timeOf(result.checkedAt)} 기준`;
    if (result.times.length === 0) {
      message.info(`${condition} · 신청할 수 있는 시간이 없습니다.`);
      return;
    }
    message.info(`${condition} · 고르면 위의 시간에 채워집니다.`);
    times.replaceChildren(...result.times.map((time) =>
      button(formatAvailableTime(time, result.checkedAt), () => onPick(periodOf(time.startAt, time.endAt)))));
  }

  function clear() {
    // 늦게 온 이전 응답이 지운 목록을 다시 채우지 않게 한다.
    latest(async () => {});
    message.clear();
    times.replaceChildren();
  }

  return { elements: [message.element, times], show, clear };
}
