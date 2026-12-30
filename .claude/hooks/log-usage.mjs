// 토큰 사용량을 세션 기록에서 집계해 Git 저장소 밖 ../ai-log/에 저장한다.
//   전체 집계: node .claude/hooks/log-usage.mjs --all
//   Stop, SessionEnd 훅: 인자 없이 실행. 현재 세션만 다시 계산한다.
//
// 훅의 선택 이유
// - Stop: 응답이 끝날 때마다 갱신한다. 사용자가 중단하면 실행되지 않지만, 매번 세션 전체를
//   새로 계산하므로 다음 실행 때 반영된다.
// - SessionEnd: 마지막 Stop 뒤에 끝난 서브에이전트와 중단된 응답을 반영한다.
// - 집계는 분리된 프로세스에서 한다. 기록이 커질수록 느려지고 SessionEnd의 기본 제한은 1.5초다.
//   async 훅은 경고가 사용자에게 보이지 않고, claude -p가 끝날 때 강제 종료되어 쓰지 않는다.
// - 실패하면 종료 코드 1을 쓴다. 두 이벤트 모두 stderr를 경고로만 보여준다.
//   종료 코드 2는 Stop에서 Claude가 응답을 계속하게 하므로 쓰지 않는다.
import { execFileSync, spawn } from 'node:child_process';
import {
  copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, renameSync, rmSync, statSync, writeFileSync,
} from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const SCRIPT = fileURLToPath(import.meta.url);
const FIELDS = ['input', 'cacheWrite', 'cacheRead', 'output'];
const SESSION_ID = /^[\w-]+$/;
// 세션 기록은 비동기로 저장되어 훅이 실행될 때 마지막 응답이 빠져 있을 수 있다.
const SETTLE_MS = 1000;
const LOCK_WAIT_MS = 60_000;
const LOCK_STALE_MS = 5 * 60_000;
// PROMPTS.md의 시각은 초 단위이고 훅이 실행된 때라서 세션 기록의 입력 시각과 조금 다르다.
const PROMPT_MATCH_MS = 10_000;

// ---------- 경로와 파일 ----------

// log-prompt.mjs와 같이, worktree에서 실행해도 원본 저장소를 기준으로 경로를 정한다.
function findPaths() {
  const gitDir = git('rev-parse', '--path-format=absolute', '--git-common-dir').trim();
  const repo = resolve(gitDir, '..');
  const log = resolve(repo, '..', 'ai-log');
  return {
    repo,
    usage: join(log, 'usage'),
    transcripts: join(log, 'transcripts'),
    prompts: join(log, 'PROMPTS.md'),
    report: join(log, 'TOKEN_USAGE.md'),
    lock: join(log, 'usage', '.lock'),
    lastError: join(log, 'usage', '.last-error'),
  };
}

function git(...args) {
  return execFileSync('git', args, { cwd: dirname(SCRIPT), encoding: 'utf8', windowsHide: true });
}

function sleep(ms) {
  Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms);
}

// 읽는 쪽이 쓰다 만 파일을 보지 않도록 임시 파일을 만든 뒤 이름을 바꾼다.
function replaceFile(target, write) {
  const temp = `${target}.${process.pid}.tmp`;
  try {
    mkdirSync(dirname(target), { recursive: true });
    write(temp);
    for (let attempt = 1; ; attempt++) {
      try {
        renameSync(temp, target);
        return;
      } catch (error) {
        // Windows에서는 다른 프로그램이 파일을 열고 있으면 잠시 실패할 수 있다.
        if (attempt === 20 || !['EPERM', 'EACCES', 'EBUSY'].includes(error.code)) throw error;
        sleep(50);
      }
    }
  } finally {
    rmSync(temp, { force: true });
  }
}

// 세션별 데이터 저장부터 보고서 작성까지 한 번에 하나만 실행한다.
// 나누면 다른 세션의 데이터를 읽기 전에 만든 보고서가 최신 보고서를 덮어쓸 수 있다.
function withLock(paths, work) {
  mkdirSync(paths.usage, { recursive: true });
  const token = String(process.pid);
  const deadline = Date.now() + LOCK_WAIT_MS;
  for (;;) {
    try {
      writeFileSync(paths.lock, token, { flag: 'wx' });
      break;
    } catch (error) {
      if (!['EEXIST', 'EPERM', 'EACCES', 'EBUSY'].includes(error.code)) throw error;
      if (isStaleLock(paths.lock)) rmSync(paths.lock, { force: true });
      else if (Date.now() > deadline) {
        throw existsSync(paths.lock) ? new Error('다른 집계가 끝나지 않아 잠금을 얻지 못했습니다') : error;
      }
      else sleep(50);
    }
  }
  try {
    return work();
  } finally {
    if (readIfExists(paths.lock) === token) rmSync(paths.lock, { force: true });
  }
}

// 강제 종료된 프로세스가 남긴 잠금인지 확인한다.
function isStaleLock(lock) {
  const stat = statSync(lock, { throwIfNoEntry: false });
  if (!stat) return false;
  if (Date.now() - stat.mtimeMs > LOCK_STALE_MS) return true;
  const pid = Number(readIfExists(lock));
  // 만든 직후라 아직 번호가 없을 수 있다.
  if (!pid) return false;
  try {
    process.kill(pid, 0);
    return false;
  } catch (error) {
    return error.code === 'ESRCH';
  }
}

function readIfExists(file) {
  try {
    return readFileSync(file, 'utf8');
  } catch (error) {
    if (['ENOENT', 'EPERM', 'EACCES', 'EBUSY'].includes(error.code)) return null;
    throw error;
  }
}

function listFiles(dir) {
  if (!existsSync(dir)) return [];
  return readdirSync(dir, { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile())
    .map((entry) => join(entry.parentPath, entry.name).slice(dir.length + 1))
    .sort();
}

// ---------- 세션 하나의 집계 ----------

// 원본을 백업한 뒤 백업을 읽는다. 원본이 자동 삭제된 세션도 같은 방법으로 계산된다.
function updateSession(paths, sessionId, sourceDir) {
  if (sourceDir) backup(sourceDir, paths.transcripts, sessionId);
  const main = join(paths.transcripts, `${sessionId}.jsonl`);
  if (!existsSync(main)) return false;
  const summary = summarize(sessionId, main, join(paths.transcripts, sessionId, 'subagents'));
  replaceFile(join(paths.usage, `${sessionId}.json`), (temp) =>
    writeFileSync(temp, `${JSON.stringify(summary, null, 2)}\n`));
  return true;
}

function backup(sourceDir, targetDir, sessionId) {
  const files = [
    `${sessionId}.jsonl`,
    ...listFiles(join(sourceDir, sessionId, 'subagents')).map((file) => join(sessionId, 'subagents', file)),
  ];
  for (const file of files) {
    const source = statSync(join(sourceDir, file), { throwIfNoEntry: false });
    if (!source) continue;
    const saved = statSync(join(targetDir, file), { throwIfNoEntry: false });
    // 기록은 뒤에 추가되기만 한다. 원본이 백업보다 작으면 잘린 것이므로 백업을 지킨다.
    const changed = !saved || (file.endsWith('.jsonl') ? source.size > saved.size : source.mtimeMs > saved.mtimeMs);
    if (changed) replaceFile(join(targetDir, file), (temp) => copyFileSync(join(sourceDir, file), temp));
  }
}

function summarize(sessionId, mainFile, subagentDir) {
  const messages = new Map();
  const openers = new Map();
  let startedAt = null;
  let brokenLines = 0;

  const read = (file, isSubagentFile) => {
    let linkAt = null;
    let promptId = null;
    const { rows, broken } = readRows(file);
    brokenLines += broken;
    for (const row of rows) {
      if (row.timestamp && (!startedAt || row.timestamp < startedAt)) startedAt = row.timestamp;
      // 서브에이전트의 사용량은 응답 시각이 아니라 작업을 받은 시각의 프롬프트에 연결한다.
      // 백그라운드로 실행되어 다음 프롬프트 뒤에 끝날 수 있기 때문이다.
      if (isSubagentFile && row.timestamp && (!linkAt || (row.promptId && row.promptId !== promptId))) {
        linkAt = row.timestamp;
        promptId = row.promptId ?? promptId;
      }
      if (!isSubagentFile && row.type === 'user' && row.promptId && !openers.has(row.promptId)) {
        // isMeta는 사용자가 아니라 Claude Code가 넣은 입력이라 앞 프롬프트의 작업으로 본다.
        openers.set(row.promptId, row.isMeta || row.isSidechain ? null : row.timestamp);
      }
      addMessage(messages, row, isSubagentFile, linkAt);
    }
  };

  read(mainFile, false);
  for (const file of listFiles(subagentDir)) {
    if (file.endsWith('.jsonl')) read(join(subagentDir, file), true);
  }
  return {
    sessionId,
    startedAt,
    brokenLines,
    promptTimes: [...openers.values()].filter(Boolean),
    messages: [...messages.values()],
  };
}

function readRows(file) {
  const lines = readFileSync(file, 'utf8').split('\n');
  const rows = [];
  let broken = 0;
  lines.forEach((line, index) => {
    if (!line.trim()) return;
    try {
      const row = JSON.parse(line);
      if (row && typeof row === 'object') rows.push(row);
    } catch {
      // 줄바꿈 없이 끝난 마지막 줄은 아직 쓰는 중일 수 있어 깨진 줄로 세지 않는다.
      if (index < lines.length - 1) broken++;
    }
  });
  return { rows, broken };
}

function addMessage(messages, row, isSubagentFile, linkAt) {
  const message = row.message;
  // <synthetic>은 오류 안내처럼 모델을 호출하지 않고 만든 응답이다.
  if (row.type !== 'assistant' || !message?.usage || message.model === '<synthetic>') return;
  const id = message.id ?? row.requestId ?? row.uuid;
  if (!id) return;
  const usage = {
    input: count(message.usage.input_tokens),
    cacheWrite: count(message.usage.cache_creation_input_tokens),
    cacheRead: count(message.usage.cache_read_input_tokens),
    output: count(message.usage.output_tokens),
  };
  const known = messages.get(id);
  if (known) {
    // 응답 하나가 내용 블록마다 한 줄씩 저장된다. 값이 다르면 더 늦게까지 센 큰 값을 쓴다.
    for (const field of FIELDS) known[field] = Math.max(known[field], usage[field]);
    return;
  }
  messages.set(id, {
    id,
    linkAt: linkAt ?? row.timestamp ?? null,
    model: message.model ?? '알 수 없음',
    source: isSubagentFile || row.isSidechain ? 'subagent' : 'main',
    branch: row.gitBranch ?? null,
    ...usage,
  });
}

function count(value) {
  return Number.isFinite(value) ? value : 0;
}

// ---------- 전체 집계 대상 찾기 ----------

// 이 저장소의 세션과 원본 폴더를 찾는다. 폴더 이름은 경로의 기호를 모두 -로 바꾼 것이라
// 다른 폴더와 겹칠 수 있으므로, 기록 속 작업 폴더가 이 저장소나 worktree인지도 확인한다.
function findSessions(paths, promptSessions) {
  const sessions = new Map();
  for (const file of existsSync(paths.transcripts) ? readdirSync(paths.transcripts) : []) {
    if (file.endsWith('.jsonl')) sessions.set(file.slice(0, -6), null);
  }
  const projects = join(process.env.CLAUDE_CONFIG_DIR || join(homedir(), '.claude'), 'projects');
  if (!existsSync(projects)) return sessions;

  const worktrees = git('worktree', 'list', '--porcelain').split(/\r?\n/)
    .filter((line) => line.startsWith('worktree ')).map((line) => line.slice('worktree '.length));
  const roots = [paths.repo, ...worktrees].map(normalize);
  const prefixes = roots.map(slug);
  const isInside = (cwd) => {
    const path = normalize(cwd);
    return roots.some((root) => path === root || path.startsWith(`${root}/`));
  };

  for (const folder of readdirSync(projects, { withFileTypes: true })) {
    if (!folder.isDirectory()) continue;
    const dir = join(projects, folder.name);
    const similar = prefixes.some((prefix) => slug(folder.name).startsWith(prefix));
    for (const file of readdirSync(dir)) {
      if (!file.endsWith('.jsonl')) continue;
      const sessionId = file.slice(0, -6);
      // PROMPTS.md에는 이 저장소의 세션만 있으므로, 삭제된 외부 worktree의 세션도 찾을 수 있다.
      const included = sessions.has(sessionId) || promptSessions.has(sessionId) ||
        (similar && readRows(join(dir, file)).rows.some((row) => row.cwd && isInside(row.cwd)));
      if (included) sessions.set(sessionId, dir);
    }
  }
  return sessions;
}

function normalize(path) {
  const unified = path.replace(/\\/g, '/').replace(/\/+$/, '');
  return process.platform === 'win32' ? unified.toLowerCase() : unified;
}

function slug(path) {
  return path.replace(/[^a-zA-Z0-9]/g, '-').slice(0, 200).toLowerCase();
}

// ---------- 보고서 ----------

// 제목과 세션 ID만 읽는다. 원문은 코드 펜스 안에 있으므로 건너뛴다.
function readPrompts(file) {
  const prompts = [];
  let fence = null;
  let time = null;
  for (const line of (readIfExists(file) ?? '').split(/\r?\n/)) {
    if (fence) {
      if (line === fence) fence = null;
      continue;
    }
    const heading = /^## (\d{4}-\d\d-\d\d) (\d\d:\d\d:\d\d) ([+-]\d\d:\d\d)$/.exec(line);
    const session = /^- 세션: ([\w-]+)$/.exec(line);
    if (heading) time = Date.parse(`${heading[1]}T${heading[2]}${heading[3]}`);
    else if (session && time !== null) {
      prompts.push({ time, sessionId: session[1] });
      time = null;
    } else fence = /^(`{3,})/.exec(line)?.[1] ?? null;
  }
  return prompts.sort((a, b) => a.time - b.time);
}

// 같은 세션에서 사용 시각 직전에 입력한 프롬프트를 찾는다.
function linkPrompt(message, session, prompts) {
  const at = Date.parse(message.linkAt);
  const prompt = prompts.findLast((item) => item.time <= at);
  if (!prompt) return null;
  // PROMPTS.md에 없는 입력이 그 사이에 있으면 앞 프롬프트의 사용량으로 잘못 세지 않는다.
  const missing = session.promptTimes.map((time) => Date.parse(time)).some((time) =>
    time <= at && time > prompt.time + PROMPT_MATCH_MS &&
    !prompts.some((item) => Math.abs(item.time - time) <= PROMPT_MATCH_MS));
  return missing ? null : prompt;
}

function collect(paths) {
  const sessions = readdirSync(paths.usage)
    .filter((file) => file.endsWith('.json'))
    .map((file) => JSON.parse(readFileSync(join(paths.usage, file), 'utf8')))
    .sort((a, b) => compare(a.startedAt, b.startedAt) || compare(a.sessionId, b.sessionId));
  const prompts = readPrompts(paths.prompts);

  // 이어서 하거나 복제한 세션에는 앞 세션의 응답이 복사될 수 있다. 프롬프트와 연결되는 세션,
  // 먼저 시작한 세션 순으로 한 곳에서만 센다.
  const owners = new Map();
  for (const session of sessions) {
    const own = prompts.filter((prompt) => prompt.sessionId === session.sessionId);
    for (const message of session.messages) {
      const item = { ...message, session, prompt: linkPrompt(message, session, own) };
      const owner = owners.get(message.id);
      if (!owner || (!owner.prompt && item.prompt)) owners.set(message.id, item);
    }
  }
  return { sessions, prompts, messages: [...owners.values()] };
}

function compare(a, b) {
  return (a ?? '') < (b ?? '') ? -1 : (a ?? '') > (b ?? '') ? 1 : 0;
}

function sum(items) {
  const total = { responses: 0, input: 0, cacheWrite: 0, cacheRead: 0, output: 0 };
  for (const item of items) {
    total.responses += item.responses ?? 1;
    for (const field of FIELDS) total[field] += item[field];
  }
  return total;
}

function groupBy(items, key) {
  const groups = new Map();
  for (const item of items) {
    const value = key(item);
    if (!groups.has(value)) groups.set(value, []);
    groups.get(value).push(item);
  }
  return groups;
}

const cells = (total) => [total.responses, ...FIELDS.map((field) => total[field])]
  .map((value) => value.toLocaleString('en-US'));

function table(labels, rows) {
  const header = [...labels, '응답 수', '입력', '캐시 쓰기', '캐시 읽기', '출력'];
  const align = [...labels.map(() => '---'), '---:', '---:', '---:', '---:', '---:'];
  return [header, align, ...rows]
    .map((row) => `| ${row.map((cell) => String(cell).replace(/\|/g, '\\|')).join(' | ')} |`).join('\n');
}

function localTime(value) {
  if (value === null || value === undefined) return '알 수 없음';
  const date = new Date(value);
  const pad = (n) => String(n).padStart(2, '0');
  const offset = -date.getTimezoneOffset();
  const abs = Math.abs(offset);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ` +
    `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())} ` +
    `${offset < 0 ? '-' : '+'}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`;
}

function buildReport({ sessions, prompts, messages }) {
  const modelGroups = [...groupBy(messages, (item) => item.model)].sort(([a], [b]) => compare(a, b))
    .map(([model, items]) => ({
      model,
      main: sum(items.filter((item) => item.source === 'main')),
      subagent: sum(items.filter((item) => item.source === 'subagent')),
    }));
  const mainTotal = sum(modelGroups.map((group) => group.main));
  const subagentTotal = sum(modelGroups.map((group) => group.subagent));
  const modelTotal = sum([mainTotal, subagentTotal]);

  const bySession = groupBy(messages, (item) => item.session);
  const sessionGroups = sessions.map((session) => {
    const items = bySession.get(session) ?? [];
    return { session, total: sum(items), branches: [...new Set(items.map((item) => item.branch).filter(Boolean))] };
  });
  const sessionTotal = sum(sessionGroups.map((group) => group.total));

  const byPrompt = groupBy(messages.filter((item) => item.prompt), (item) => item.prompt);
  const promptGroups = prompts.map((prompt) => ({ prompt, total: sum(byPrompt.get(prompt) ?? []) }));
  const unlinkedGroups = [...groupBy(messages.filter((item) => !item.prompt), (item) => item.session)]
    .map(([session, items]) => ({ session, total: sum(items) }));
  const linkedTotal = sum(promptGroups.map((group) => group.total));
  const unlinkedTotal = sum(unlinkedGroups.map((group) => group.total));
  const promptTotal = sum([linkedTotal, unlinkedTotal]);

  const matched = new Set([modelTotal, sessionTotal, promptTotal].map((total) => JSON.stringify(total))).size === 1;
  const recorded = new Set(sessions.map((session) => session.sessionId));
  const prompted = new Set(prompts.map((prompt) => prompt.sessionId));
  const onlyPrompts = [...prompted].filter((id) => !recorded.has(id));
  const onlyRecords = [...recorded].filter((id) => !prompted.has(id));
  const brokenLines = sessions.reduce((total, session) => total + session.brokenLines, 0);
  const idList = (ids) => (ids.length ? ids.map((id) => `\`${id}\``).join(', ') : '없음');

  const text = `# 토큰 사용량

<!-- .claude/hooks/log-usage.mjs가 만드는 파일이다. 직접 수정하지 않는다. -->

- 마지막 갱신: ${localTime(Date.now())}
- 1, 2, 3의 합계: ${matched ? '일치' : '**불일치**'}
- PROMPTS.md에만 있는 세션: ${idList(onlyPrompts)}
- 세션 기록에만 있는 세션: ${idList(onlyRecords)}
- 읽지 못한 줄: ${brokenLines.toLocaleString('en-US')}개

## 계산 방법

- 이 저장소와 worktree에서 실행한 Claude Code 세션의 메인, 서브에이전트 기록을 읽는다.
- 같은 응답이 여러 줄이나 여러 세션에 있으면 메시지 ID로 한 번만 센다.
- 입력은 캐시를 쓰지 않은 입력 토큰이다. 캐시 쓰기, 캐시 읽기와 겹치지 않는다.
- 프롬프트별 사용량은 같은 세션에서 직전에 입력한 프롬프트에 연결한다. 서브에이전트는 작업을 받은 시각을 기준으로 한다.
- 세션 기록에 응답으로 남지 않는 내부 호출(컨텍스트 압축 등)은 포함되지 않는다. 실제 사용량은 이보다 많다.

## 1. 모델별

${table(['모델', '구분'], [
    ...modelGroups.flatMap(({ model, main, subagent }) => [
      [model, '메인', ...cells(main)],
      [model, '서브에이전트', ...cells(subagent)],
      [model, '합계', ...cells(sum([main, subagent]))],
    ]),
    ['**전체**', '메인', ...cells(mainTotal)],
    ['**전체**', '서브에이전트', ...cells(subagentTotal)],
    ['**전체**', '**합계**', ...cells(modelTotal)],
  ])}

## 2. 세션별

브랜치는 응답이 있었던 순서로 적는다. \`HEAD\`는 첫 커밋 전이거나 브랜치를 벗어난 상태다.

${table(['시작 시각', '세션 ID', '브랜치'], [
    ...sessionGroups.map(({ session, total, branches }) =>
      [localTime(session.startedAt), session.sessionId, branches.join(', ') || '-', ...cells(total)]),
    ['**합계**', '', '', ...cells(sessionTotal)],
  ])}

## 3. 프롬프트별

원문은 \`PROMPTS.md\`에서 같은 시각과 세션 ID로 찾는다. 사용량이 0이면 그 입력 뒤에 저장된 응답이 없는 것이다.

${table(['시각', '세션 ID'], [
    ...promptGroups.map(({ prompt, total }) => [localTime(prompt.time), prompt.sessionId, ...cells(total)]),
    ['**연결한 사용량**', '', ...cells(linkedTotal)],
    ['**연결할 수 없는 사용량**', '', ...cells(unlinkedTotal)],
    ['**합계**', '', ...cells(promptTotal)],
  ])}

### 연결할 수 없는 사용량

${unlinkedGroups.length
    ? table(['세션 시작 시각', '세션 ID'], unlinkedGroups.map(({ session, total }) =>
      [localTime(session.startedAt), session.sessionId, ...cells(total)]))
    : '없음'}
`;
  return { text, matched, total: modelTotal, onlyPrompts, onlyRecords, brokenLines };
}

function writeReport(paths) {
  const report = buildReport(collect(paths));
  replaceFile(paths.report, (temp) => writeFileSync(temp, report.text));
  if (!report.matched) throw new Error('모델별, 세션별, 프롬프트별 합계가 서로 다릅니다');
  return report;
}

// ---------- 실행 ----------

function runAll() {
  const paths = findPaths();
  const { report, sessionCount } = withLock(paths, () => {
    const promptSessions = new Set(readPrompts(paths.prompts).map((prompt) => prompt.sessionId));
    const sessions = findSessions(paths, promptSessions);
    for (const [sessionId, dir] of sessions) updateSession(paths, sessionId, dir);
    return { report: writeReport(paths), sessionCount: sessions.size };
  });
  rmSync(paths.lastError, { force: true });
  const [responses, input, cacheWrite, cacheRead, output] = cells(report.total);
  console.log(`세션 ${sessionCount}개, 응답 ${responses}개를 집계했습니다. 1, 2, 3의 합계가 일치합니다.`);
  console.log(`입력 ${input} / 캐시 쓰기 ${cacheWrite} / 캐시 읽기 ${cacheRead} / 출력 ${output}`);
  if (report.onlyPrompts.length) console.log(`PROMPTS.md에만 있는 세션: ${report.onlyPrompts.join(', ')}`);
  if (report.onlyRecords.length) console.log(`세션 기록에만 있는 세션: ${report.onlyRecords.join(', ')}`);
  if (report.brokenLines) console.log(`읽지 못한 줄: ${report.brokenLines}개`);
}

function runHook() {
  const input = JSON.parse(readFileSync(0, 'utf8'));
  if (!SESSION_ID.test(input.session_id ?? '')) throw new Error('입력에 올바른 session_id가 없습니다');
  if (typeof input.transcript_path !== 'string') throw new Error('입력에 transcript_path가 없습니다');
  const paths = findPaths();
  mkdirSync(paths.usage, { recursive: true });
  spawn(process.execPath, [SCRIPT, '--session', input.session_id, dirname(input.transcript_path)], {
    detached: true, stdio: 'ignore', windowsHide: true,
  }).unref();
  // 분리된 프로세스의 실패는 바로 보여줄 수 없어 다음 훅에서 알린다.
  const lastError = readIfExists(paths.lastError);
  if (lastError) {
    rmSync(paths.lastError, { force: true });
    throw new Error(`지난 집계에서 ${lastError}`);
  }
}

function runSession(sessionId, sourceDir) {
  const paths = findPaths();
  try {
    sleep(SETTLE_MS);
    withLock(paths, () => {
      // 입력 없이 끝난 세션에는 기록이 없다.
      if (updateSession(paths, sessionId, sourceDir)) writeReport(paths);
    });
  } catch (error) {
    replaceFile(paths.lastError, (temp) => writeFileSync(temp, describe(error)));
    throw error;
  }
}

// 오류 문구의 경로에 사용자 이름이 들어갈 수 있어 홈 폴더를 ~로 바꾼다.
function describe(error) {
  return String(error?.message ?? error).replaceAll(homedir(), '~');
}

const [mode, ...args] = process.argv.slice(2);
try {
  if (mode === '--all') runAll();
  else if (mode === '--session') runSession(...args);
  else if (mode === undefined) runHook();
  else throw new Error(`모르는 인자입니다: ${mode}`);
} catch (error) {
  console.error(`토큰 사용량 기록 실패: ${describe(error)}`);
  console.error('작업에는 영향이 없습니다. 복구: node .claude/hooks/log-usage.mjs --all');
  process.exitCode = 1;
}
