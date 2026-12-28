// UserPromptSubmit 훅: 입력 원문을 Git 저장소 밖 ../ai-log/PROMPTS.md 끝에 추가한다.
import { execFileSync } from 'node:child_process';
import { appendFileSync, mkdirSync, readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// 현재 폴더와 무관하게, worktree에서 실행해도 원본 저장소를 기준으로 경로를 정한다.
function findLogFile() {
  const hookDir = dirname(fileURLToPath(import.meta.url));
  const gitDir = execFileSync(
    'git',
    ['rev-parse', '--path-format=absolute', '--git-common-dir'],
    { cwd: hookDir, encoding: 'utf8' },
  ).trim();
  return resolve(gitDir, '..', '..', 'ai-log', 'PROMPTS.md');
}

function localTime(date) {
  const pad = (n) => String(n).padStart(2, '0');
  const offset = -date.getTimezoneOffset();
  const abs = Math.abs(offset);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ` +
    `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())} ` +
    `${offset < 0 ? '-' : '+'}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`;
}

// 원문의 백틱보다 긴 코드 펜스로 감싸 원문을 고치지 않고도 문서가 깨지지 않게 한다.
function toEntry(prompt, sessionId, date) {
  const longest = Math.max(0, ...(prompt.match(/`+/g) ?? []).map((run) => run.length));
  const fence = '`'.repeat(Math.max(3, longest + 1));
  return `\n## ${localTime(date)}\n\n- 세션: ${sessionId}\n\n${fence}text\n${prompt}\n${fence}\n`;
}

try {
  const input = JSON.parse(readFileSync(0, 'utf8'));
  if (typeof input.prompt !== 'string') throw new Error('입력에 prompt가 없습니다');
  const logFile = findLogFile();
  mkdirSync(dirname(logFile), { recursive: true });
  appendFileSync(logFile, toEntry(input.prompt, input.session_id, new Date()), 'utf8');
} catch (error) {
  // 기록이 조용히 누락되지 않도록 입력을 막고(종료 코드 2) 이유를 보여준다.
  console.error(`프롬프트 기록 실패: ${error.message}`);
  process.exit(2);
}
