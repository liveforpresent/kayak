import { get, post, saveBooking } from './api.js';
import { bookingFields, bookingRequest } from './booking-form.js';
import { button, el, field, latestOnly, messageBox, openDialog, options, pager } from './dom.js';
import { outcomeOf, savedMessage, statusLabel } from './labels.js';
import { formatDateTime, formatPeriod, periodOf } from './time.js';

/** 내 예약: 목록, 변경, 취소, 조기 반납. */
export async function myBookingsView(root) {
  const period = el('select', { onchange: () => { message.clear(); list.replaceChildren(); pages.replaceChildren(); load(0); } }, options([['UPCOMING', '예정'], ['PAST', '지난 예약']]));
  const message = messageBox();
  const listMessage = messageBox();
  const list = el('ul', { className: 'cards' });
  const pages = el('div');
  const latest = latestOnly();
  let shownPage = 0;

  async function load(page) {
    const { stale, result, error } = await latest(() => get('/api/bookings/me', { period: period.value, page }));
    if (stale) return;
    listMessage.clear();
    if (error) {
      listMessage.error(error.message);
      return;
    }
    shownPage = page;
    list.replaceChildren(...result.bookings.map((booking) => bookingCard(booking, actions)));
    pages.replaceChildren(...[pager(result, load)].filter(Boolean));
    if (result.bookings.length === 0) listMessage.info('예약이 없습니다.');
  }

  const done = async (text) => {
    message.info(text);
    await load(shownPage);
  };
  /** 그 사이 상태가 바뀌어 실패했을 때도 목록을 최신으로 맞춘다. */
  const request = async (path) => {
    try {
      return await post(path);
    } catch (error) {
      await load(shownPage);
      throw error;
    }
  };
  const actions = {
    change: async (booking) => {
      message.clear();
      try {
        const { places } = await get('/api/places');
        openChangeDialog(booking, places, done, () => load(shownPage));
      } catch (error) {
        message.error(error.message);
      }
    },
    cancel: (booking) => openDialog({
      title: '예약 취소',
      content: el('p', {}, `${booking.placeName} ${formatPeriod(booking.startAt, booking.endAt)} 예약을 취소합니다. 되돌릴 수 없습니다.`),
      confirmLabel: '예약 취소',
      action: async () => {
        await request(`/api/bookings/${booking.id}/cancel`);
        await done('취소했습니다.');
      },
    }),
    returnEarly: (booking) => openDialog({
      title: '조기 반납',
      content: el('p', {}, `${booking.placeName} 이용을 일찍 끝냅니다. 종료 시각은 지금 시각을 30분 단위로 올린 시각이 되고 되돌릴 수 없습니다.`),
      confirmLabel: '조기 반납',
      action: async () => {
        const { endAt } = await request(`/api/bookings/${booking.id}/return-early`);
        await done(`반납했습니다. 종료 시각은 ${formatDateTime(endAt)}입니다.`);
      },
    }),
  };

  root.replaceChildren(el('h2', {}, '내 예약'), field('구분', period), message.element, listMessage.element, list, pages);
  await load(0);
}

/** 버튼은 지금 상태에서 할 수 있는 일만 보여준다. 실제로 할 수 있는지는 API가 판단한다. */
function bookingCard(booking, actions) {
  const { status } = booking;
  const outcome = outcomeOf(booking);
  const upcoming = status === 'PENDING' || status === 'CONFIRMED';
  return el('li', {},
    el('h3', {}, booking.title, el('strong', { className: 'badge' }, statusLabel(status))),
    el('p', {}, `${booking.placeName} (${booking.placeId}) · ${booking.building} ${booking.floor}층`),
    el('p', {}, `${formatPeriod(booking.startAt, booking.endAt)} · ${booking.attendeeCount}명`),
    el('p', {}, `목적: ${booking.purpose}`),
    outcome ? el('p', { className: 'outcome' }, outcome) : null,
    el('div', { className: 'actions' },
      upcoming ? [button('변경', () => actions.change(booking)), button('취소', () => actions.cancel(booking))] : null,
      status === 'IN_USE' ? button('조기 반납', () => actions.returnEarly(booking)) : null));
}

const valuesOf = (booking) => ({ ...booking, period: periodOf(booking.startAt, booking.endAt) });

/**
 * 다시 승인받아야 하는 변경이면 API가 저장하지 않고 안내한다. 그때 나오는 확인란을 직접 켜야 확인한 것으로 보낸다(BR-31).
 * 버튼을 다시 누르는 것만으로 확인하게 하면 더블클릭이 안내를 건너뛴다.
 * 그 사이 예약이 바뀌었으면 최신 내용을 다시 채우고, 사용자가 확인한 뒤 직접 저장하게 한다(BR-42).
 */
function openChangeDialog(booking, places, onDone, onOutdated) {
  const fields = bookingFields({ places, values: valuesOf(booking) });
  let version = booking.version;
  const confirmed = el('input', { type: 'checkbox' });
  const confirmation = el('label', { hidden: true }, confirmed, '거절되거나 만료되면 예약이 종료되는 것을 확인했습니다');
  const askConfirmation = (needed) => {
    confirmation.hidden = !needed;
    confirmed.required = needed;
    confirmed.checked = false;
  };
  // 안내를 본 뒤 내용을 고치면 그 내용으로 다시 안내받는다.
  for (const event of ['input', 'change']) fields.element.addEventListener(event, () => askConfirmation(false));

  openDialog({
    title: '예약 변경',
    content: el('div', {}, fields.element, confirmation),
    confirmLabel: '변경',
    action: async () => {
      try {
        const body = { ...bookingRequest(fields.value()), expectedVersion: version, reapprovalConfirmed: confirmed.checked };
        const changed = await saveBooking(`/api/bookings/${booking.id}/change`, body);
        await onDone(savedMessage('변경', changed.status));
      } catch (error) {
        askConfirmation(error.code === 'REAPPROVAL_NOT_CONFIRMED');
        // 저장됐는지 확인하라고 안내하므로 창 뒤의 목록을 최신으로 맞춘다.
        if (error.status === 0) await onOutdated();
        if (error.code === 'VERSION_MISMATCH') {
          const current = await get(`/api/bookings/${booking.id}`);
          version = current.version;
          fields.set(valuesOf(current));
          await onOutdated();
          throw new Error(`그 사이 예약이 바뀌어 최신 내용을 불러왔습니다(${statusLabel(current.status)}). 확인한 뒤 다시 저장해 주세요.`);
        }
        throw error;
      }
    },
  });
}
