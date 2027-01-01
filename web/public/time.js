// 시각은 PC의 시간대와 관계없이 한국 시간으로 다룬다. API도 한국 시간(+09:00)으로 응답한다.
const HOUR = 60 * 60 * 1000;
const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토'];

const pad = (number) => String(number).padStart(2, '0');

/** 한국 시간의 날짜와 시각을 `getUTC*`로 읽을 수 있게 9시간을 더한다. */
const inKorea = (epochMillis) => new Date(epochMillis + 9 * HOUR).toISOString();

export const dateOf = (iso) => iso.slice(0, 10);
export const timeOf = (iso) => iso.slice(11, 16);

export function addDays(date, days) {
  const moved = new Date(`${date}T00:00:00Z`);
  moved.setUTCDate(moved.getUTCDate() + days);
  return moved.toISOString().slice(0, 10);
}

export const daysBetween = (from, to) => (Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / (24 * HOUR);

/** 00:00부터 30분 간격. 종료 시각에는 하루의 끝인 24:00도 넣는다. */
export function timeOptions({ includeMidnightEnd = false } = {}) {
  const options = [];
  for (let minute = 0; minute < 24 * 60; minute += 30) options.push(`${pad(Math.floor(minute / 60))}:${pad(minute % 60)}`);
  return includeMidnightEnd ? [...options, '24:00'] : options;
}

/** 입력한 날짜와 시각을 API 형식으로 바꾼다. API가 24:00을 받지 않아 다음 날 00:00으로 보낸다. */
export function toIso(date, time) {
  return time === '24:00' ? `${addDays(date, 1)}T00:00:00+09:00` : `${date}T${time}:00+09:00`;
}

/** 입력한 시작부터 종료까지의 분. 규칙에 맞는 길이인지는 API가 검사한다. */
export const minutesOf = ({ startDate, startTime, endDate, endTime }) =>
  (Date.parse(toIso(endDate, endTime)) - Date.parse(toIso(startDate, startTime))) / (60 * 1000);

/** 지금 이용할 수 있도록 현재 시각이 속한 30분 구간부터 1시간을 기본값으로 쓴다. */
export function defaultPeriod(epochMillis) {
  const start = Math.floor(epochMillis / (HOUR / 2)) * (HOUR / 2);
  return periodOf(inKorea(start), inKorea(start + HOUR));
}

/** API의 시작과 종료를 입력 칸의 값으로 바꾼다. */
export function periodOf(startAt, endAt) {
  return { startDate: dateOf(startAt), startTime: timeOf(startAt), endDate: dateOf(endAt), endTime: timeOf(endAt) };
}

export function formatDate(date) {
  return `${date} (${WEEKDAYS[new Date(`${date}T00:00:00Z`).getUTCDay()]})`;
}

export function formatPeriod(startAt, endAt) {
  const start = `${formatDate(dateOf(startAt))} ${timeOf(startAt)}`;
  if (dateOf(startAt) === dateOf(endAt)) return `${start}~${timeOf(endAt)}`;
  if (timeOf(endAt) === '00:00' && addDays(dateOf(startAt), 1) === dateOf(endAt)) return `${start}~24:00`;
  return `${start}~${formatDate(dateOf(endAt))} ${timeOf(endAt)}`;
}

/** 날짜를 정해 찾은 시간이므로 시작 날짜는 쓰지 않는다. 판단한 시각에 이미 시작했으면 즉시 이용이다(BR-14). */
export function formatAvailableTime({ startAt, endAt }, checkedAt) {
  const nextDay = dateOf(startAt) !== dateOf(endAt);
  const end = nextDay ? (timeOf(endAt) === '00:00' ? '24:00' : `다음 날 ${timeOf(endAt)}`) : timeOf(endAt);
  const immediate = Date.parse(startAt) <= Date.parse(checkedAt) ? ' (지금 시작)' : '';
  return `${timeOf(startAt)}~${end}${immediate}`;
}

export const formatDateTime = (iso) => `${formatDate(dateOf(iso))} ${timeOf(iso)}`;
