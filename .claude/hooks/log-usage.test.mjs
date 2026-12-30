// 실행: node --test ".claude/hooks/*.test.mjs"
// 실제 세션 기록은 읽지 않는다. 임시 폴더에 저장소와 예시 기록을 만들고 스크립트를 복사해 실행한다.
import assert from 'node:assert/strict';
import { execFileSync, spawn, spawnSync } from 'node:child_process';
import {
  appendFileSync, copyFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, realpathSync, rmSync,
  utimesSync, writeFileSync,
} from 'node:fs';
import { homedir, tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterEach, beforeEach, describe, test } from 'node:test';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

const SOURCE = join(dirname(fileURLToPath(import.meta.url)), 'log-usage.mjs');
const A = 'aaaaaaaa-0000-4000-8000-000000000001';
const B = 'bbbbbbbb-0000-4000-8000-000000000002';
const SECRET = '대화 내용 hong@example.com';

let root;
let repo;
let log;
let projects;
let script;

beforeEach(() => {
  root = realpathSync.native(mkdtempSync(join(tmpdir(), 'log-usage-')));
  repo = join(root, 'project');
  log = join(root, 'ai-log');
  projects = join(root, 'claude', 'projects');
  script = install(repo);
  git('init', '--quiet', '--initial-branch=main');
  mkdirSync(log);
});

afterEach(() => rmSync(root, { recursive: true, force: true, maxRetries: 20, retryDelay: 100 }));

function install(dir) {
  const target = join(dir, '.claude', 'hooks', 'log-usage.mjs');
  mkdirSync(dirname(target), { recursive: true });
  copyFileSync(SOURCE, target);
  return target;
}

function git(...args) {
  execFileSync('git', ['-c', 'user.name=test', '-c', 'user.email=test@example.com', ...args], { cwd: repo });
}

const env = () => ({ ...process.env, CLAUDE_CONFIG_DIR: join(root, 'claude') });
const run = (args, options) => spawnSync(process.execPath, [script, ...args], { env: env(), encoding: 'utf8', ...options });
const folder = (cwd) => join(projects, cwd.replace(/[^a-zA-Z0-9]/g, '-'));
const at = (minute, second = 0) => new Date(Date.UTC(2026, 0, 5, 1, minute, second)).toISOString();

function runAll() {
  const result = run(['--all']);
  assert.equal(result.status, 0, result.stderr);
  return result.stdout;
}

function runSession(sessionId, cwd = repo) {
  const result = run(['--session', sessionId, folder(cwd)]);
  assert.equal(result.status, 0, result.stderr);
}

function hook(sessionId, event = 'Stop') {
  const input = { session_id: sessionId, transcript_path: join(folder(repo), `${sessionId}.jsonl`), hook_event_name: event };
  return run([], { input: JSON.stringify(input) });
}

function user(minute, promptId, extra = {}) {
  return { type: 'user', promptId, timestamp: at(minute), cwd: repo, gitBranch: 'main', message: { role: 'user', content: SECRET }, ...extra };
}

function reply(minute, id, usage, extra = {}) {
  const [input, cacheWrite, cacheRead, output] = usage;
  return {
    type: 'assistant', timestamp: at(minute, 30), cwd: repo, gitBranch: 'main', ...extra,
    message: {
      id, model: 'model-main', stop_reason: 'end_turn', content: [{ type: 'text', text: SECRET }], ...extra.message,
      usage: {
        input_tokens: input, cache_creation_input_tokens: cacheWrite, cache_read_input_tokens: cacheRead, output_tokens: output,
      },
    },
  };
}

const toLines = (rows) => rows.map((row) => (typeof row === 'string' ? row : `${JSON.stringify(row)}\n`)).join('');

function record(sessionId, rows, cwd = repo) {
  const file = join(folder(cwd), `${sessionId}.jsonl`);
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, toLines(rows));
  return file;
}

function recordAgent(sessionId, name, rows) {
  const file = join(folder(repo), sessionId, 'subagents', `agent-${name}.jsonl`);
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, toLines(rows));
  return file;
}

function prompt(sessionId, minute, text = '입력') {
  const time = new Date(Date.parse(at(minute)) + 9 * 3600_000).toISOString().slice(0, 19).replace('T', ' ');
  appendFileSync(join(log, 'PROMPTS.md'), `\n## ${time} +09:00\n\n- 세션: ${sessionId}\n\n\`\`\`text\n${text}\n\`\`\`\n`);
}

const report = () => readFileSync(join(log, 'TOKEN_USAGE.md'), 'utf8');
const stable = () => report().replace(/^- 마지막 갱신: .*$/m, '');

// 표에서 label이 모두 들어 있는 줄의 숫자를 읽는다: 응답 수, 입력, 캐시 쓰기, 캐시 읽기, 출력
function rowsOf(section, ...labels) {
  const body = report().split(/^## /m).find((part) => part.startsWith(section));
  return body.split('\n').filter((line) => line.startsWith('|') && labels.every((label) => line.includes(label)))
    .map((line) => line.split('|').slice(-6, -1).map((cell) => Number(cell.trim().replaceAll(',', ''))));
}
const total = () => rowsOf('1.', '**전체**', '**합계**')[0];

async function waitFor(check) {
  for (let i = 0; i < 200; i++) {
    if (check()) return;
    await delay(50);
  }
  assert.fail('시간 안에 끝나지 않았습니다');
}

describe('집계 기준', () => {
  test('여러 줄로 저장된 응답은 한 번만 세고 네 종류를 구분한다', () => {
    prompt(A, 0);
    record(A, [user(0, 'p1'), reply(1, 'm1', [1, 20, 300, 4000]), reply(1, 'm1', [1, 20, 300, 4000]), reply(2, 'm2', [5, 6, 7, 8])]);
    runAll();
    assert.deepEqual(total(), [2, 6, 26, 307, 4008]);
  });

  test('다른 세션에 복사된 응답은 프롬프트와 연결되는 원래 세션에서 한 번만 센다', () => {
    prompt(A, 0);
    prompt(B, 10);
    const original = [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4])];
    record(A, original);
    // B가 정렬에서 앞서도 A에 남아야 하므로 시작 시각을 더 이르게 둔다.
    record(B, [{ type: 'system', timestamp: at(-5), cwd: repo }, ...original, user(10, 'p2'), reply(11, 'm2', [10, 20, 30, 40])]);
    runAll();
    assert.deepEqual(total(), [2, 11, 22, 33, 44]);
    assert.deepEqual(rowsOf('2.', A), [[1, 1, 2, 3, 4]]);
    assert.deepEqual(rowsOf('2.', B), [[1, 10, 20, 30, 40]]);
    assert.deepEqual(rowsOf('3.', '연결할 수 없는'), [[0, 0, 0, 0, 0]]);
  });

  test('서브에이전트를 구분하고, 늦게 끝나도 작업을 받은 프롬프트에 연결한다', () => {
    prompt(A, 0);
    prompt(A, 10);
    record(A, [user(0, 'p1'), reply(1, 'm1', [1, 1, 1, 1]), user(10, 'p2'), reply(11, 'm2', [2, 2, 2, 2])]);
    const agent = { isSidechain: true, message: { model: 'model-sub' } };
    const file = recordAgent(A, 'x', [user(2, 'p1', { isSidechain: true }), reply(3, 's1', [10, 10, 10, 10], agent)]);
    runSession(A);
    assert.deepEqual(rowsOf('1.', 'model-sub', '서브에이전트'), [[1, 10, 10, 10, 10]]);

    appendFileSync(file, toLines([reply(15, 's2', [100, 100, 100, 100], agent)]));
    runSession(A);
    assert.deepEqual(rowsOf('1.', '**전체**', '메인'), [[2, 3, 3, 3, 3]]);
    assert.deepEqual(rowsOf('1.', '**전체**', '서브에이전트'), [[2, 110, 110, 110, 110]]);
    assert.deepEqual(rowsOf('3.', A), [[3, 111, 111, 111, 111], [1, 2, 2, 2, 2]]);
  });

  test('중단된 응답은 저장된 만큼 세고, 다음 실행 때 더하지 않고 새로 계산한다', () => {
    prompt(A, 0);
    const partial = { message: { stop_reason: null } };
    const file = record(A, [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4], partial)]);
    runSession(A);
    assert.deepEqual(total(), [1, 1, 2, 3, 4]);

    appendFileSync(file, toLines([reply(1, 'm1', [1, 2, 3, 50]), reply(2, 'm2', [1, 1, 1, 1], partial)]));
    runSession(A);
    runSession(A);
    assert.deepEqual(total(), [2, 2, 3, 4, 51]);
  });

  test('깨진 줄은 건너뛰고 개수를 알리며, 쓰는 중인 마지막 줄은 세지 않는다', () => {
    prompt(A, 0);
    record(A, [user(0, 'p1'), '{"type":"assistant","mess\n', 'null\n', reply(1, 'm1', [1, 2, 3, 4]), '{"type":"assis']);
    assert.match(runAll(), /읽지 못한 줄: 1개/);
    assert.deepEqual(total(), [1, 1, 2, 3, 4]);
    assert.match(report(), /읽지 못한 줄: 1개/);
  });

  test('모델을 호출하지 않은 오류 안내는 응답으로 세지 않는다', () => {
    record(A, [user(0, 'p1'), reply(1, 'e1', [0, 0, 0, 0], { message: { model: '<synthetic>' } })]);
    runAll();
    assert.deepEqual(total(), [0, 0, 0, 0, 0]);
  });
});

describe('집계 대상', () => {
  test('worktree의 세션은 포함하고 이름이 비슷한 다른 폴더의 세션은 제외한다', () => {
    const inside = join(repo, '.claude', 'worktrees', 'x');
    // 두 경로는 세션 기록 폴더의 이름이 같다.
    const similar = `${repo}--claude-worktrees-x`;
    record(A, [{ ...user(0, 'p1'), cwd: inside }, reply(1, 'm1', [1, 1, 1, 1])], inside);
    record(B, [{ ...user(0, 'p1'), cwd: similar }, { ...reply(1, 'm2', [9, 9, 9, 9]), cwd: similar }], similar);
    runAll();
    assert.deepEqual(total(), [1, 1, 1, 1, 1]);
    assert.equal(existsSync(join(log, 'transcripts', `${B}.jsonl`)), false);
  });

  test('worktree에서 실행해도 원본 저장소 옆의 ai-log에 쓴다', () => {
    git('commit', '--quiet', '--allow-empty', '-m', 'init');
    const outside = join(root, 'elsewhere', 'tree');
    git('worktree', 'add', '--quiet', outside);
    script = install(outside);
    record(A, [{ ...user(0, 'p1'), cwd: outside }, reply(1, 'm1', [1, 2, 3, 4])], outside);
    runAll();
    assert.deepEqual(total(), [1, 1, 2, 3, 4]);
    assert.equal(existsSync(join(root, 'elsewhere', 'ai-log')), false);
  });

  test('원본이 삭제되면 백업을 읽고, 잘린 원본으로 백업을 덮어쓰지 않는다', () => {
    const file = record(A, [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4])]);
    recordAgent(A, 'x', [reply(2, 's1', [5, 5, 5, 5])]);
    runAll();
    const before = stable();
    writeFileSync(file, '');
    runAll();
    assert.equal(stable(), before);
    rmSync(projects, { recursive: true });
    runAll();
    assert.equal(stable(), before);
  });

  test('세션 기록 원본을 수정하지 않는다', () => {
    const file = record(A, [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4]), '깨진 줄\n']);
    const before = readFileSync(file);
    runAll();
    runSession(A);
    assert.deepEqual(readFileSync(file), before);
    assert.deepEqual(readFileSync(join(log, 'transcripts', `${A}.jsonl`)), before);
  });
});

describe('TOKEN_USAGE.md', () => {
  test('PROMPTS.md에 없는 입력의 사용량과 한쪽에만 있는 세션을 따로 표시한다', () => {
    prompt(A, 0, '## 2026-01-05 10:05:00 +09:00\n\n- 세션: 원문 속 가짜 제목');
    prompt('cccccccc-only-prompts', 0);
    record(A, [
      user(0, 'p1'), reply(1, 'm1', [1, 1, 1, 1]),
      user(5, 'p2'), reply(6, 'm2', [2, 2, 2, 2]),
      user(8, 'p3', { isMeta: true }), reply(9, 'm3', [4, 4, 4, 4]),
    ]);
    record(B, [user(0, 'p1'), reply(1, 'm4', [8, 8, 8, 8])]);
    runAll();
    assert.deepEqual(rowsOf('3.', '연결한 사용량'), [[1, 1, 1, 1, 1]]);
    assert.deepEqual(rowsOf('3.', '**연결할 수 없는'), [[3, 14, 14, 14, 14]]);
    assert.deepEqual(rowsOf('3.', '**합계**'), [total()]);
    assert.deepEqual(rowsOf('2.', '**합계**'), [total()]);
    assert.match(report(), /1, 2, 3의 합계: 일치/);
    assert.match(report(), /PROMPTS\.md에만 있는 세션: `cccccccc-only-prompts`\n/);
    assert.match(report(), new RegExp(`세션 기록에만 있는 세션: \`${B}\`\n`));
  });

  test('결과에 대화 내용, 이메일, 경로를 넣지 않는다', () => {
    prompt(A, 0, SECRET);
    record(A, [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4])]);
    runAll();
    const files = readdirSync(join(log, 'usage')).map((name) => join(log, 'usage', name));
    for (const file of [join(log, 'TOKEN_USAGE.md'), ...files]) {
      const text = readFileSync(file, 'utf8');
      assert.doesNotMatch(text, /대화 내용|@example|log-usage-|[A-Z]:\\/, file);
      assert.equal(text.includes(homedir()), false, file);
    }
  });
});

describe('자동 기록', () => {
  test('두 세션이 동시에 끝나도 모두 반영되고, 전체 집계와 결과가 같다', async () => {
    for (const [id, name] of [[A, 'a'], [B, 'b']]) {
      prompt(id, 0);
      record(id, [user(0, `p-${name}`), reply(1, `m-${name}`, [1, 2, 3, 4])]);
      recordAgent(id, name, [reply(2, `s-${name}`, [10, 20, 30, 40])]);
    }
    const start = (id) => new Promise((done) => {
      spawn(process.execPath, [script, '--session', id, folder(repo)], { env: env(), stdio: 'ignore' }).on('exit', done);
    });
    assert.deepEqual(await Promise.all([A, B, A, B, A, B].map(start)), [0, 0, 0, 0, 0, 0]);
    assert.deepEqual(total(), [4, 22, 44, 66, 88]);
    assert.deepEqual(readdirSync(join(log, 'usage')).sort(), [`${A}.json`, `${B}.json`]);

    const automatic = stable();
    runAll();
    assert.equal(stable(), automatic);
  });

  for (const event of ['Stop', 'SessionEnd']) {
    test(`${event} 훅은 출력 없이 끝나고 뒤에서 기록한다`, async () => {
      prompt(A, 0);
      record(A, [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4])]);
      const result = hook(A, event);
      assert.deepEqual([result.status, result.stdout, result.stderr], [0, '', '']);
      await waitFor(() => existsSync(join(log, 'TOKEN_USAGE.md')) && !existsSync(join(log, 'usage', '.lock')));
      assert.deepEqual(total(), [1, 1, 2, 3, 4]);
    });
  }

  test('강제 종료된 집계가 남긴 잠금은 무시한다', () => {
    record(A, [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4])]);
    mkdirSync(join(log, 'usage'));
    const lock = join(log, 'usage', '.lock');
    const ended = spawnSync(process.execPath, ['-e', '']).pid;
    writeFileSync(lock, String(ended));
    runSession(A);
    writeFileSync(lock, '');
    utimesSync(lock, new Date(0), new Date(0));
    runSession(A);
    assert.equal(existsSync(lock), false);
  });
});

describe('실패', () => {
  test('잘못된 입력은 종료 코드 1로 경고만 한다', () => {
    for (const input of ['', '{', '{}', JSON.stringify({ session_id: '../x', transcript_path: 'x' })]) {
      const result = run([], { input });
      assert.equal(result.status, 1, input);
      assert.equal(result.stdout, '');
      assert.match(result.stderr, /토큰 사용량 기록 실패.*\n.*--all/);
    }
  });

  test('뒤에서 실패한 집계는 다음 훅이 한 번 알리고, 전체 집계로 복구한다', async () => {
    record(A, [user(0, 'p1'), reply(1, 'm1', [1, 2, 3, 4])]);
    writeFileSync(join(log, 'transcripts'), '폴더를 만들 수 없게 막는다');
    const lastError = join(log, 'usage', '.last-error');
    assert.equal(hook(A).status, 0);
    await waitFor(() => existsSync(lastError));
    assert.equal(readFileSync(lastError, 'utf8').includes(homedir()), false);

    rmSync(join(log, 'transcripts'));
    const next = hook(A);
    assert.equal(next.status, 1);
    assert.match(next.stderr, /지난 집계에서/);
    await waitFor(() => existsSync(join(log, 'TOKEN_USAGE.md')) && !existsSync(join(log, 'usage', '.lock')));
    assert.equal(hook(A).status, 0);
    runAll();
    assert.deepEqual(total(), [1, 1, 2, 3, 4]);
  });
});
