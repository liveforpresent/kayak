/** API가 거절했거나 응답하지 않은 요청. [message]는 사용자에게 그대로 보여준다. */
export class ApiError extends Error {
  constructor(status, problem) {
    super(messageOf(status, problem));
    this.status = status;
    this.code = problem?.code;
  }
}

/** 규칙을 어긴 이유는 API의 설명을 그대로 쓴다. Spring이 만든 영어 설명만 바꾼다. */
export function messageOf(status, problem) {
  if (/[가-힣]/.test(problem?.detail ?? '')) return problem.detail;
  if (isUnanswered(status)) return '서버에 연결할 수 없습니다. 잠시 뒤 다시 시도해 주세요.';
  if (status === 400) return '입력한 내용을 확인해 주세요.';
  return '요청을 처리하지 못했습니다.';
}

/** 응답을 받지 못해 서버가 요청을 처리했는지 알 수 없다. 502와 504는 api 앞의 nginx가 보낸다. */
const isUnanswered = (status) => status === 0 || status === 502 || status === 504;

export function csrfTokenIn(cookies) {
  const cookie = cookies.split('; ').find((item) => item.startsWith('XSRF-TOKEN='));
  return cookie && decodeURIComponent(cookie.slice('XSRF-TOKEN='.length));
}

/** 빈 조건은 빼고 여러 값은 이름을 되풀이한다. */
export function queryOf(conditions) {
  const query = new URLSearchParams();
  for (const [name, value] of Object.entries(conditions)) {
    for (const item of [value].flat()) {
      if (item !== undefined && item !== null && item !== '') query.append(name, item);
    }
  }
  return query.toString();
}

let onSignedOut = () => {};

/** 로그인이 끝난 상태에서 요청했을 때 할 일을 정한다. */
export function handleSignedOut(handler) {
  onSignedOut = handler;
}

export const get = (path, conditions = {}) => {
  const query = queryOf(conditions);
  return send(query ? `${path}?${query}` : path, { cache: 'no-store' });
};

export const post = async (path, body) => send(path, await writeOptions(json(body)));

/** 예약을 신청하거나 변경한다. 응답을 받지 못했어도 저장됐을 수 있으므로 다시 시도하기 전에 확인하게 한다. */
export async function saveBooking(path, booking) {
  const options = await writeOptions(json(booking));
  try {
    const saved = await send(path, options);
    if (saved) return saved;
  } catch (error) {
    if (!isUnanswered(error.status)) throw error;
  }
  throw new ApiError(0, { detail: "응답을 받지 못했습니다. 이미 저장됐을 수 있으니 '내 예약'에서 먼저 확인해 주세요." });
}

/** 로그인은 폼 형식으로 보낸다. */
export const postForm = async (path, fields) => send(path, await writeOptions({ body: new URLSearchParams(fields) }));

const json = (body) =>
  (body === undefined ? {} : { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });

async function writeOptions(options) {
  // 토큰은 응답의 쿠키로 받는다. 로그인하면 지워지므로 없을 때마다 새로 받는다.
  if (!csrfTokenIn(document.cookie)) await send('/api/health', { cache: 'no-store' });
  const headers = { ...options.headers, 'X-XSRF-TOKEN': csrfTokenIn(document.cookie) ?? '' };
  return { ...options, method: 'POST', headers };
}

async function send(path, options) {
  let response;
  try {
    response = await fetch(path, options);
  } catch {
    throw new ApiError(0);
  }
  const body = await response.json().catch(() => undefined);
  if (response.ok) return body;
  const error = new ApiError(response.status, body);
  if (error.code === 'UNAUTHENTICATED') onSignedOut();
  throw error;
}
