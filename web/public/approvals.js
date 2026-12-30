import { get, post } from './api.js';
import { button, el, field, latestOnly, messageBox, openDialog, pager, whileDisabled } from './dom.js';
import { formatDateTime, formatPeriod } from './time.js';

/** 승인 대기(관리자). 처리한 뒤에는 순서가 밀리므로 첫 페이지를 다시 불러온다(BR-46). */
export async function approvalsView(root) {
  const message = messageBox();
  const listMessage = messageBox();
  const list = el('ul', { className: 'cards' });
  const pages = el('div');
  const latest = latestOnly();

  async function load(page) {
    const { stale, result, error } = await latest(() => get('/api/admin/bookings/pending', { page }));
    if (stale) return;
    listMessage.clear();
    if (error) {
      listMessage.error(error.message);
      return;
    }
    list.replaceChildren(...result.bookings.map((booking) => pendingCard(booking, { approve, reject })));
    pages.replaceChildren(...[pager(result, load)].filter(Boolean));
    if (result.bookings.length === 0) listMessage.info('승인을 기다리는 예약이 없습니다.');
  }

  async function approve(booking, pressed) {
    message.clear();
    try {
      await whileDisabled([pressed], () => post(`/api/admin/bookings/${booking.id}/approve`, { expectedVersion: booking.version }));
      message.info(`'${booking.title}' 예약을 승인했습니다.`);
    } catch (error) {
      message.error(error.message);
    }
    // 그 사이 바뀌어 실패했을 때도 최신 내용을 보여준다(BR-42).
    await load(0);
  }

  function reject(booking) {
    message.clear();
    const reason = el('textarea', { rows: 3, required: true });
    openDialog({
      title: '예약 거절',
      content: el('div', {}, el('p', {}, `${booking.bookerName}의 '${booking.title}' 예약을 거절합니다. 사유는 예약자에게 보입니다.`), field('사유', reason)),
      confirmLabel: '거절',
      action: async () => {
        try {
          await post(`/api/admin/bookings/${booking.id}/reject`, { expectedVersion: booking.version, reason: reason.value });
          message.info(`'${booking.title}' 예약을 거절했습니다.`);
        } catch (error) {
          // 그 사이 바뀌었으면 창을 닫고 최신 목록에서 다시 고르게 한다(BR-42).
          if (error.status !== 409) throw error;
          message.error(error.message);
        }
        await load(0);
      },
    });
  }

  root.replaceChildren(el('h2', {}, '승인 대기'), message.element, listMessage.element, list, pages);
  await load(0);
}

function pendingCard(booking, { approve, reject }) {
  return el('li', {},
    el('h3', {}, booking.title),
    el('p', {}, `${booking.placeName} (${booking.placeId}) · ${booking.building} ${booking.floor}층`),
    el('p', {}, `${formatPeriod(booking.startAt, booking.endAt)} · ${booking.attendeeCount}명`),
    el('p', {}, `목적: ${booking.purpose}`),
    el('p', {}, `신청: ${booking.bookerName}, ${formatDateTime(booking.createdAt)}`),
    booking.bookedByMe
      ? el('p', {}, '본인의 예약은 다른 관리자가 처리해야 합니다.')
      : el('div', { className: 'actions' },
        button('승인', (event) => approve(booking, event.currentTarget)), button('거절', () => reject(booking))));
}
