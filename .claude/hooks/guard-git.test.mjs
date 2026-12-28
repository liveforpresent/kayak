// 실행: node --test ".claude/hooks/*.test.mjs"
// 명령 문자열은 판정만 하고 실행하지 않는다. 푸시는 임시 폴더의 로컬 저장소로만 한다.
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, before, describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { evaluate } from './guard-git.mjs';

const HOOKS = dirname(fileURLToPath(import.meta.url));
const decide = (command, options) => evaluate(command, { branch: 'feat/x', ...options })?.decision ?? 'pass';

// 두 도구에서 결과가 같아야 하는 명령
const BOTH = {
  deny: [
    'git push origin main',
    'git push -u origin main',
    'git push origin HEAD:main',
    'git push origin feat/x:refs/heads/main',
    'git push origin :main',
    'git push origin --delete main',
    'git push --all origin',
    'git push --mirror',
    'git push origin "refs/heads/*:refs/heads/*"',
    'git -C ../project push origin main',
    'git --no-pager push origin main',
    'git.exe push origin main',
    'git status; git push origin main',
    'git push origin main 2>&1 | cat',
    'git switch main; git push',
    'git push --force',
    'git push -f origin feat/x',
    'git push -uf origin feat/x',
    'git push --force-with-lease origin feat/x',
    'git push --force-with-lease=feat/x origin feat/x',
    'git push origin +feat/x',
    'git push --no-verify origin feat/x',
    'git send-pack origin feat/x',
    'git commit --no-verify -m "x"',
    'git commit -m "x" --no-verify',
    'git commit -n -m "x"',
    'git commit -anm "x"',
    'git -C . commit -n -m "x"',
    'git -c core.hooksPath=none commit -m "x"',
    'git config core.hooksPath none',
    'git config --unset core.hooksPath',
    'gh pr merge 1 --squash',
    'gh pr merge 1 -s',
    'gh pr merge 1 --rebase --delete-branch',
    'gh pr merge 1 -dr',
    'gh api -X PUT repos/o/r/pulls/1/merge',
    'gh api --method=PUT repos/o/r/pulls/1/merge',
    'gh api repos/o/r/merges -f base=main -f head=feat/x',
    'gh api -X PATCH repos/o/r/git/refs/heads/main -f sha=abc',
    'bash -c "git push origin main"',
    'powershell -Command "git push origin main"',
  ],
  ask: [
    'gh pr merge 1 --merge',
    'gh pr merge 1 --merge --delete-branch',
    'gh pr merge',
    'gh -R o/r pr merge 1 --merge',
    'gh pr merge -R o/r 1 --merge',
    'gh pr view 1; gh pr merge 1 --merge',
  ],
  pass: [
    'git push',
    'git push -u origin feat/x',
    'git push -u origin HEAD',
    'git push --dry-run origin feat/x',
    'git push -n origin feat/x',
    'git push origin feat/main',
    'git push origin --delete feat/x',
    'git push --follow-tags origin feat/x',
    'git push origin feat/x # main',
    'git pull --ff-only origin main',
    'git fetch origin main',
    'git commit -m "docs: main push 규칙"',
    'git commit -m "-n"',
    'git commit -am "no"',
    'git commit -F message.txt',
    'git log -n 5 main',
    'git config core.hooksPath',
    'git config core.hooksPath .claude/hooks',
    'gh pr create --base main --title "x"',
    'gh pr checks 1',
    'gh pr view 1 --json mergeable',
    'gh api repos/o/r/pulls/1/merge',
    'echo "git push origin main"',
    'npm test',
  ],
};

const BASH = {
  deny: [
    'git push origin HEAD && git push origin main',
    'FOO=1 git push origin main',
    '/usr/bin/git push origin main',
    '(git push origin main)',
    'echo "$(git push origin main)"',
    'echo `git push origin main`',
    'git push \\\n  origin main',
    'GIT_CONFIG_KEY_0=core.hooksPath git commit -m x',
    "cat <<'EOF' > note.txt\ntext\nEOF\ngit push origin main",
  ],
  ask: ['cd web && gh pr merge 1 --merge'],
  pass: [
    "git commit -m \"$(cat <<'EOF'\ndocs: 규칙\n\ngit push origin main\nEOF\n)\"",
    "cat <<'EOF' > note.txt\ngit push origin main\nEOF",
  ],
};

const POWERSHELL = {
  deny: [
    '& git push origin main',
    '& "C:\\Program Files\\Git\\bin\\git.exe" push origin main',
    'GIT push origin main',
    'if ($?) {git push origin main}',
    'git push `\r\n  origin main',
    'Invoke-Expression "git push origin main"',
  ],
  ask: ['if ($?) { gh pr merge 1 --merge }'],
  pass: ["git commit -m @'\ndocs: 규칙\n\ngit push origin main\n'@"],
};

for (const [tool, powershell, tables] of [['Bash', false, [BOTH, BASH]], ['PowerShell', true, [BOTH, POWERSHELL]]]) {
  describe(`${tool} 명령 판정`, () => {
    for (const table of tables) {
      for (const [expected, commands] of Object.entries(table)) {
        for (const command of commands) {
          test(`${expected}: ${JSON.stringify(command)}`, () => assert.equal(decide(command, { powershell }), expected));
        }
      }
    }
  });
}

describe('현재 브랜치에 따른 푸시', () => {
  for (const command of ['git push', 'git push origin', 'git push origin HEAD', 'git push origin 2>&1']) {
    test(`main에서 차단: ${command}`, () => assert.equal(decide(command, { branch: 'main' }), 'deny'));
  }
  test('main에서 브랜치를 만든 뒤에는 허용', () => {
    assert.equal(decide('git switch -c feat/y && git push -u origin HEAD', { branch: 'main' }), 'pass');
  });
  test('브랜치를 알 수 없으면 차단', () => {
    assert.equal(decide('git push', { branch: undefined, cwd: join(tmpdir(), 'no-such-directory') }), 'deny');
  });
});

describe('훅 프로세스', () => {
  const run = (input) => spawnSync('node', [join(HOOKS, 'guard-git.mjs')], { input, encoding: 'utf8' });
  const payload = (tool, command) => JSON.stringify({ tool_name: tool, tool_input: { command }, cwd: HOOKS });

  for (const tool of ['Bash', 'PowerShell']) {
    test(`${tool}: 차단은 종료 코드 2`, () => {
      const { status, stderr } = run(payload(tool, 'git push origin main'));
      assert.equal(status, 2);
      assert.match(stderr, /main 직접 푸시/);
    });
    test(`${tool}: 머지는 ask 응답`, () => {
      const { status, stdout } = run(payload(tool, 'gh pr merge 1 --merge'));
      assert.equal(status, 0);
      assert.equal(JSON.parse(stdout).hookSpecificOutput.permissionDecision, 'ask');
    });
    test(`${tool}: 일반 명령은 출력 없이 통과`, () => {
      const { status, stdout } = run(payload(tool, 'git status'));
      assert.deepEqual([status, stdout], [0, '']);
    });
  }
  test('입력을 읽지 못하면 차단', () => assert.equal(run('not json').status, 2));
});

describe('pre-push 훅', () => {
  let root;
  let work;
  const git = (...args) => spawnSync('git', ['-C', work, ...args], { encoding: 'utf8' });
  const ok = (...args) => {
    const result = git(...args);
    assert.equal(result.status, 0, result.stderr);
    return result.stdout.trim();
  };
  const commit = (message) => ok('commit', '-q', '--allow-empty', '-m', message);
  const remoteOid = (ref) => ok('ls-remote', 'origin', ref).split('\t')[0];

  before(() => {
    root = mkdtempSync(join(tmpdir(), 'guard-git-'));
    work = join(root, 'work');
    spawnSync('git', ['init', '-q', '--bare', join(root, 'remote.git')]);
    spawnSync('git', ['init', '-q', '-b', 'main', work]);
    ok('config', 'user.name', 'test');
    ok('config', 'user.email', 'test@example.invalid');
    ok('remote', 'add', 'origin', join(root, 'remote.git'));
    commit('first');
    ok('push', '-q', 'origin', 'main'); // 훅을 켜기 전에 원격 main을 준비한다
    ok('config', 'core.hooksPath', HOOKS);
    ok('switch', '-q', '-c', 'feat/x');
    commit('second');
  });
  after(() => rmSync(root, { recursive: true, force: true }));

  test('기능 브랜치의 생성, 추가, 삭제는 허용', () => {
    ok('push', '-q', 'origin', 'feat/x');
    commit('third');
    ok('push', '-q', 'origin', 'feat/x');
    assert.equal(remoteOid('refs/heads/feat/x'), ok('rev-parse', 'HEAD'));
    ok('push', '-q', 'origin', 'feat/x:feat/y');
    ok('push', '-q', 'origin', '--delete', 'feat/y');
  });
  test('main 푸시와 삭제를 차단', () => {
    const before = remoteOid('refs/heads/main');
    for (const refspec of ['feat/x:main', ':main']) {
      const { status, stderr } = git('push', 'origin', refspec);
      assert.notEqual(status, 0);
      assert.match(stderr, /main 직접 푸시 금지/);
    }
    assert.equal(remoteOid('refs/heads/main'), before);
  });
  test('이력을 덮어쓰는 강제 푸시를 차단', () => {
    ok('push', '-q', 'origin', 'feat/x:feat/z');
    const before = remoteOid('refs/heads/feat/z');
    ok('commit', '-q', '--amend', '--allow-empty', '-m', 'rewritten');
    for (const option of ['--force', '--force-with-lease']) {
      const { status, stderr } = git('push', option, 'origin', 'feat/x:feat/z');
      assert.notEqual(status, 0);
      assert.match(stderr, /강제 푸시 금지/);
    }
    assert.equal(remoteOid('refs/heads/feat/z'), before);
  });
});
