import { get, saveBooking } from './api.js';
import { availableTimes } from './available-times.js';
import { bookingFields, bookingRequest, periodFields } from './booking-form.js';
import { button, el, field, latestOnly, messageBox, options, whileDisabled } from './dom.js';
import { placeFacts, savedMessage, statusLabel } from './labels.js';
import { defaultPeriod, formatPeriod, toIso } from './time.js';

/** 장소 찾기: 검색, 일정, 신청. */
export async function placesView(root) {
  const { places: all } = await get('/api/places');
  const choices = (values) => options([['', '전체'], ...[...new Set(values)].sort().map((value) => [value])]);

  const building = el('select', {}, choices(all.map((place) => place.building)));
  const floor = el('select', {}, choices(all.map((place) => place.floor)));
  const attendeeCount = el('input', { type: 'number', step: '1' });
  const amenities = [...new Set(all.flatMap((place) => place.amenities))].sort()
    .map((value) => el('input', { type: 'checkbox', value }));
  const period = periodFields(defaultPeriod(Date.now()));
  const onlyAvailable = el('input', { type: 'checkbox' });
  const message = messageBox();
  const submit = el('button', { type: 'submit' }, '찾기');
  const results = el('ul', { className: 'cards' });
  const detail = el('section', { ariaLabel: '선택한 장소' });
  const latest = latestOnly();

  async function search() {
    message.clear();
    const conditions = {
      building: building.value,
      floor: floor.value,
      attendeeCount: attendeeCount.value,
      amenities: amenities.filter((item) => item.checked).map((item) => item.value),
    };
    const { startDate, startTime, endDate, endTime } = period.value();
    const { stale, result, error } = await latest(() => (onlyAvailable.checked
      ? get('/api/places/available', { ...conditions, startAt: toIso(startDate, startTime), endAt: toIso(endDate, endTime) })
      : get('/api/places', conditions)));
    if (stale) return;
    if (error) {
      results.replaceChildren();
      message.error(error.message);
      return;
    }
    results.replaceChildren(...result.places.map((place) => placeCard(place, () => {
      detail.replaceChildren(...placeDetail(place, period.value(), attendeeCount.value));
      detail.scrollIntoView();
    })));
    if (result.places.length === 0) message.info('조건에 맞는 장소가 없습니다.');
  }

  root.replaceChildren(
    el('h2', {}, '장소 찾기'),
    el('form', { onsubmit: (event) => { event.preventDefault(); whileDisabled([submit], search); } },
      el('div', { className: 'fields' },
        field('건물', building), field('층', floor), field('인원', attendeeCount), period.elements),
      el('div', { className: 'checks' },
        amenities.map((input) => el('label', {}, input, input.value)),
        el('label', {}, onlyAvailable, '위 시간에 예약할 수 있는 장소만')),
      submit),
    message.element, results, detail);
  await search();
}

function placeCard(place, onSelect) {
  return el('li', {},
    el('h3', {}, `${place.name} (${place.id})`, place.status === 'MAINTENANCE' ? el('strong', { className: 'badge' }, '점검 중') : null),
    el('p', {}, placeFacts(place).join(' · ')),
    place.note ? el('p', {}, place.note) : null,
    button('일정 보기와 신청', onSelect));
}

function placeDetail(place, period, attendeeCount) {
  const date = el('input', { type: 'date', value: period.startDate, required: true, onchange: () => showSchedule() });
  const scheduleMessage = messageBox();
  const schedule = el('ul', { className: 'schedule' });
  const latest = latestOnly();

  async function showSchedule() {
    if (!date.value) return;
    const { stale, result, error } = await latest(() =>
      get(`/api/places/${encodeURIComponent(place.id)}/schedule`, { startDate: date.value, endDate: date.value }));
    if (stale) return;
    scheduleMessage.clear();
    schedule.replaceChildren(...(result?.bookings ?? []).map(scheduleItem));
    if (error) scheduleMessage.error(error.message);
    else if (result.bookings.length === 0) scheduleMessage.info('이 날짜에는 예약이 없습니다.');
  }

  const fields = bookingFields({ values: { placeId: place.id, period, attendeeCount, title: '', purpose: '' } });
  const message = messageBox();
  const submit = el('button', { type: 'submit' }, '신청');
  const times = availableTimes(place.id, (picked) => {
    fields.set({ ...fields.value(), period: picked });
    message.clear();
  });
  const showTimes = button('가능한 시간 보기', () => {
    const dates = [...fields.element.querySelectorAll('input[type="date"]')];
    if (dates.every((input) => input.reportValidity())) whileDisabled([showTimes], () => times.show(fields.value().period));
  });
  const apply = async (event) => {
    event.preventDefault();
    message.clear();
    const values = fields.value();
    try {
      const booking = await whileDisabled([submit], () => saveBooking('/api/bookings', bookingRequest(values)));
      message.info(savedMessage('신청', booking.status));
      date.value = values.period.startDate;
      times.clear();
    } catch (error) {
      message.error(error.message);
      // 다른 시간을 추측해 다시 신청하지 않도록 신청할 수 있는 시간을 바로 보여준다.
      if (error.code === 'PLACE_TIME_OVERLAP') times.show(values.period);
    }
    // 겹쳐서 실패했을 때도 그 사이 바뀐 일정을 보여준다.
    await showSchedule();
  };

  showSchedule();
  return [
    el('h2', {}, `${place.name} (${place.id})`),
    el('h3', {}, '일정'), field('날짜', date), scheduleMessage.element, schedule,
    el('h3', {}, '예약 신청'), el('form', { onsubmit: apply }, fields.element, message.element,
      el('div', { className: 'actions' }, submit, showTimes), times.elements),
  ];
}

/** 구성원이 보는 타인의 예약에는 시간과 예약자만 있다(BR-04). */
function scheduleItem({ startAt, endAt, bookerName, details }) {
  const more = details ? ` · ${statusLabel(details.status)} · ${details.title} (${details.attendeeCount}명)` : '';
  return el('li', {}, `${formatPeriod(startAt, endAt)} · ${bookerName}${more}`);
}
