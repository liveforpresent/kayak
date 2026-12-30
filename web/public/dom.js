/** 요소를 만든다. 글자는 HTML로 해석하지 않으므로 사용자가 쓴 제목이나 사유도 그대로 넣는다. */
export function el(tag, props = {}, ...children) {
  const element = document.createElement(tag);
  for (const [name, value] of Object.entries(props)) {
    if (name.startsWith('on')) element.addEventListener(name.slice(2), value);
    else if (name in element && name !== 'list') element[name] = value;
    else element.setAttribute(name, value);
  }
  element.append(...children.flat().filter((child) => child !== null && child !== undefined));
  return element;
}

export const button = (label, onclick, props = {}) => el('button', { type: 'button', onclick, ...props }, label);

export const field = (label, input) => el('label', { className: 'field' }, el('span', {}, label), input);

export const options = (values) => values.map(([value, label]) => el('option', { value }, label ?? value));

/** 결과나 오류를 알리는 자리. */
export function messageBox() {
  const element = el('p', { className: 'message', hidden: true });
  element.setAttribute('role', 'status');
  const show = (text, kind) => {
    element.textContent = text;
    element.dataset.kind = kind;
    element.hidden = !text;
  };
  return { element, info: (text) => show(text, 'info'), error: (text) => show(text, 'error'), clear: () => show('', 'info') };
}

/** 처리하는 동안 버튼이나 입력 칸을 막아 같은 요청을 두 번 보내지 않는다. */
export async function whileDisabled(controls, action) {
  for (const item of controls) item.disabled = true;
  try {
    return await action();
  } finally {
    for (const item of controls) item.disabled = false;
  }
}

/** 늦게 온 이전 응답이 새 결과를 덮지 않도록 마지막 요청의 결과만 쓴다. */
export function latestOnly() {
  let current = 0;
  return async (request) => {
    const mine = ++current;
    try {
      const result = await request();
      return { stale: mine !== current, result };
    } catch (error) {
      return { stale: mine !== current, error };
    }
  };
}

/** 확인 창. 처리하는 동안에는 고치거나 닫을 수 없다. [action]이 실패하면 이유를 보여주고 창을 닫지 않는다. */
export function openDialog({ title, content, confirmLabel, action }) {
  const message = messageBox();
  const area = el('fieldset', {}, el('h2', {}, title), content, message.element,
    el('div', { className: 'actions' }, el('button', { type: 'submit' }, confirmLabel), button('닫기', () => dialog.close())));
  const form = el('form', {
    onsubmit: async (event) => {
      event.preventDefault();
      message.clear();
      try {
        await whileDisabled([area], action);
        dialog.close();
      } catch (error) {
        message.error(error.message);
      }
    },
  }, area);
  const dialog = el('dialog', {
    oncancel: (event) => { if (area.disabled) event.preventDefault(); },
    onclose: () => dialog.remove(),
  }, form);
  document.body.append(dialog);
  dialog.showModal();
}

export function closeDialogs() {
  for (const dialog of document.querySelectorAll('dialog')) dialog.close();
}

/** 이전, 다음 페이지. 한 페이지에 다 들어가면 보여주지 않는다. */
export function pager({ page, size, totalCount }, onMove) {
  const last = Math.max(0, Math.ceil(totalCount / size) - 1);
  if (page === 0 && last === 0) return null;
  return el('nav', { className: 'actions', ariaLabel: '페이지' },
    button('이전', () => onMove(page - 1), { disabled: page === 0 }),
    el('span', {}, `${page + 1} / ${last + 1}`),
    button('다음', () => onMove(page + 1), { disabled: page >= last }));
}
