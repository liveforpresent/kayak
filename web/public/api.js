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
  if (status === 0 || status === 502 || status === 504) return '서버에 연결할 수 없습니다. 잠시 뒤 다시 시도해 주세요.';
  if (status === 400) return '입력한 내용을 확인해 주세요.';
  return '요청을 처리하지 못했습니다.';
}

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

export const post = (path, body) =>
  write(path, body === undefined ? {} : { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });

/** 로그인은 폼 형식으로 보낸다. */
export const postForm = (path, fields) => write(path, { body: new URLSearchParams(fields) });

async function write(path, options) {
  // 토큰은 응답의 쿠키로 받는다. 로그인하면 지워지므로 없을 때마다 새로 받는다.
  if (!csrfTokenIn(document.cookie)) await send('/api/health', { cache: 'no-store' });
  const headers = { ...options.headers, 'X-XSRF-TOKEN': csrfTokenIn(document.cookie) ?? '' };
  return send(path, { ...options, method: 'POST', headers });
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
