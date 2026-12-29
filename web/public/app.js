const statusElement = document.querySelector('#api-status');

async function isApiUp() {
  try {
    const response = await fetch('/api/health', { cache: 'no-store' });
    return response.ok && (await response.json()).status === 'UP';
  } catch {
    return false;
  }
}

const up = await isApiUp();
statusElement.dataset.up = String(up);
statusElement.textContent = up ? '정상' : '연결할 수 없음';
