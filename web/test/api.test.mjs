import assert from 'node:assert/strict';
import { afterEach, beforeEach, test } from 'node:test';
import { ApiError, csrfTokenIn, get, handleSignedOut, messageOf, post, postForm, queryOf, saveBooking } from '../public/api.js';

let requests;
let responses;

beforeEach(() => {
  requests = [];
  responses = [];
  globalThis.document = { cookie: 'XSRF-TOKEN=token' };
  globalThis.fetch = async (path, options) => {
    requests.push({ path, ...options });
    const { status, body, cookie } = responses.shift();
    if (cookie) document.cookie = cookie;
    return new Response(body === undefined ? null : JSON.stringify(body), { status });
  };
});

afterEach(() => {
  delete globalThis.document;
  handleSignedOut(() => {});
});

test('빈 조건은 빼고 여러 값은 되풀이하며 시각의 +를 바꿔 보낸다', () => {
  assert.equal(queryOf({ building: '', floor: undefined, page: 0, amenities: ['MONITOR', 'WHITEBOARD'] }), 'page=0&amenities=MONITOR&amenities=WHITEBOARD');
  assert.equal(queryOf({ startAt: '2027-01-05T10:00:00+09:00' }), 'startAt=2027-01-05T10%3A00%3A00%2B09%3A00');
});

test('CSRF 토큰은 쿠키에서 읽는다', () => {
  assert.equal(csrfTokenIn('other=1; XSRF-TOKEN=a%2Fb'), 'a/b');
  assert.equal(csrfTokenIn('NOT-XSRF-TOKEN=1'), undefined);
});

test('거절한 이유는 API의 설명을 그대로 보여주고 영어 설명은 바꾼다', () => {
  assert.equal(messageOf(422, { detail: '정원은 6명입니다.' }), '정원은 6명입니다.');
  assert.equal(messageOf(400, { detail: 'Failed to read request' }), '입력한 내용을 확인해 주세요.');
  assert.equal(messageOf(404, { detail: 'No static resource' }), '요청을 처리하지 못했습니다.');
  assert.match(messageOf(502), /연결할 수 없습니다/);
});

test('상태를 바꾸는 요청은 CSRF 토큰과 JSON 본문을 보낸다', async () => {
  responses = [{ status: 200, body: { status: 'CONFIRMED' } }];

  assert.deepEqual(await post('/api/bookings', { title: '회의' }), { status: 'CONFIRMED' });

  const [request] = requests;
  assert.equal(request.method, 'POST');
  assert.equal(request.headers['X-XSRF-TOKEN'], 'token');
  assert.equal(request.headers['Content-Type'], 'application/json');
  assert.equal(request.body, '{"title":"회의"}');
});

test('CSRF 토큰이 없으면 먼저 받고 로그인은 폼 형식으로 보낸다', async () => {
  document.cookie = '';
  responses = [{ status: 200, body: { status: 'UP' }, cookie: 'XSRF-TOKEN=new' }, { status: 204 }];

  await postForm('/api/auth/login', { username: 'member1', password: 'a&b' });

  assert.deepEqual(requests.map((request) => request.path), ['/api/health', '/api/auth/login']);
  assert.equal(requests[1].headers['X-XSRF-TOKEN'], 'new');
  assert.equal(String(requests[1].body), 'username=member1&password=a%26b');
});

test('로그인이 끝났으면 알리고 로그인 실패나 다른 거절은 알리지 않는다', async () => {
  let signedOut = 0;
  handleSignedOut(() => { signedOut += 1; });
  responses = [
    { status: 401, body: { code: 'LOGIN_FAILED', detail: '맞지 않습니다.' } },
    { status: 403, body: { code: 'ADMIN_REQUIRED', detail: '관리자만 할 수 있습니다.' } },
    { status: 401, body: { code: 'UNAUTHENTICATED', detail: '로그인이 필요합니다.' } },
  ];

  await assert.rejects(postForm('/api/auth/login', {}), { code: 'LOGIN_FAILED', message: '맞지 않습니다.' });
  await assert.rejects(get('/api/admin/bookings/pending'), { status: 403, code: 'ADMIN_REQUIRED' });
  assert.equal(signedOut, 0);
  await assert.rejects(get('/api/bookings/me'), { code: 'UNAUTHENTICATED' });
  assert.equal(signedOut, 1);
});

test('서버에 연결하지 못하면 이유를 알린다', async () => {
  globalThis.fetch = async () => { throw new TypeError('Failed to fetch'); };

  await assert.rejects(get('/api/places'), (error) => error instanceof ApiError && /연결할 수 없습니다/.test(error.message));
});

test('신청이나 변경의 응답을 받지 못하면 다시 시도하기 전에 내 예약을 확인하게 한다', async () => {
  const unconfirmed = { status: 0, message: "응답을 받지 못했습니다. 이미 저장됐을 수 있으니 '내 예약'에서 먼저 확인해 주세요." };
  // 저장한 뒤 본문이 끊긴 201도 결과를 알 수 없다.
  responses = [{ status: 502 }, { status: 504 }, { status: 201 }];

  for (let count = responses.length; count > 0; count -= 1) await assert.rejects(saveBooking('/api/bookings', {}), unconfirmed);

  globalThis.fetch = async () => { throw new TypeError('Failed to fetch'); };
  await assert.rejects(saveBooking('/api/bookings', {}), unconfirmed);
});

test('신청의 응답을 받았으면 결과나 거절한 이유를 그대로 알린다', async () => {
  responses = [
    { status: 201, body: { status: 'CONFIRMED' } },
    { status: 409, body: { code: 'PLACE_TIME_OVERLAP', detail: '이미 예약된 시간과 겹칩니다.' } },
    { status: 503, body: { code: 'TEMPORARILY_UNAVAILABLE', detail: '요청이 몰려 처리하지 못했습니다.' } },
  ];

  assert.deepEqual(await saveBooking('/api/bookings', { title: '회의' }), { status: 'CONFIRMED' });
  assert.equal(requests[0].headers['X-XSRF-TOKEN'], 'token');
  assert.equal(requests[0].body, '{"title":"회의"}');
  await assert.rejects(saveBooking('/api/bookings', {}), { code: 'PLACE_TIME_OVERLAP', message: '이미 예약된 시간과 겹칩니다.' });
  await assert.rejects(saveBooking('/api/bookings', {}), { status: 503, message: '요청이 몰려 처리하지 못했습니다.' });
});

test('신청을 보내기 전이거나 조회, 로그인이면 연결 실패로 알린다', async () => {
  globalThis.fetch = async () => { throw new TypeError('Failed to fetch'); };
  const disconnected = { message: '서버에 연결할 수 없습니다. 잠시 뒤 다시 시도해 주세요.' };

  await assert.rejects(get('/api/places'), disconnected);
  await assert.rejects(postForm('/api/auth/login', {}), disconnected);
  // CSRF 토큰을 받지 못해 신청은 보내지 않았다.
  document.cookie = '';
  await assert.rejects(saveBooking('/api/bookings', {}), disconnected);
});
