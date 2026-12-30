import { get, handleSignedOut, post, postForm } from './api.js';
import { approvalsView } from './approvals.js';
import { button, closeDialogs, el, field, messageBox, whileDisabled } from './dom.js';
import { myBookingsView } from './my-bookings.js';
import { placesView } from './places.js';

const session = document.querySelector('#session');
const tabs = document.querySelector('#tabs');
const main = document.querySelector('main');

let signedIn = false;

const TABS = [
  { label: '장소 찾기', view: placesView },
  { label: '내 예약', view: myBookingsView },
  { label: '승인 대기', view: approvalsView, adminOnly: true },
];

async function openTab(tab) {
  for (const item of tabs.children) item.ariaCurrent = String(item.textContent === tab.label);
  // 탭마다 새 영역을 만들어, 늦게 끝난 이전 탭의 응답이 지금 화면을 덮지 않게 한다.
  const area = el('div', {}, el('p', {}, '불러오는 중'));
  main.replaceChildren(area);
  try {
    await tab.view(area);
  } catch (error) {
    area.replaceChildren(el('p', { className: 'message' }, error.message));
  }
}

function showApp(member) {
  signedIn = true;
  const admin = member.role === 'ADMIN';
  session.replaceChildren(el('span', {}, `${member.name} (${admin ? '관리자' : '구성원'})`), button('로그아웃', logout));
  tabs.replaceChildren(...TABS.filter((tab) => admin || !tab.adminOnly).map((tab) => button(tab.label, () => openTab(tab))));
  return openTab(TABS[0]);
}

function showLogin(notice = '') {
  signedIn = false;
  closeDialogs();
  session.replaceChildren();
  tabs.replaceChildren();
  const username = el('input', { type: 'text', autocomplete: 'username', required: true });
  const password = el('input', { type: 'password', autocomplete: 'current-password', required: true });
  const message = messageBox();
  message.info(notice);
  const submit = el('button', { type: 'submit' }, '로그인');
  const login = async (event) => {
    event.preventDefault();
    message.clear();
    try {
      await whileDisabled([submit], async () => {
        await postForm('/api/auth/login', { username: username.value, password: password.value });
        await showApp(await get('/api/auth/me'));
      });
    } catch (error) {
      message.error(error.message);
    }
  };
  main.replaceChildren(el('h2', {}, '로그인'),
    el('form', { className: 'login', onsubmit: login }, field('로그인 ID', username), field('비밀번호', password), message.element, submit));
}

async function logout() {
  try {
    await post('/api/auth/logout');
    showLogin();
  } catch (error) {
    // 이미 로그인이 끝났으면 로그인 화면으로 바뀌어 있다.
    if (error.code !== 'UNAUTHENTICATED') main.prepend(el('p', { className: 'message' }, error.message));
  }
}

// 요청이 연달아 실패해도 안내와 새로 입력한 값이 지워지지 않게 한 번만 바꾼다.
handleSignedOut(() => { if (signedIn) showLogin('로그인이 끝났습니다. 다시 로그인해 주세요.'); });
try {
  await showApp(await get('/api/auth/me'));
} catch (error) {
  if (error.code === 'UNAUTHENTICATED') showLogin();
  else main.replaceChildren(el('p', { className: 'message' }, error.message));
}
