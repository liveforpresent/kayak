// 실행: node --test ".claude/hooks/*.test.mjs"
// 임시 저장소에 파일을 스테이징하고 훅을 실행해 막힌 줄 번호를 확인한다.
// 이 파일도 훅의 검사를 받으므로 가짜 비밀값은 실행할 때 이어 붙인다.
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, before, describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';

const HOOK = join(dirname(fileURLToPath(import.meta.url)), 'check-secrets.mjs');
const FAKE = ['hunter', '2-real'].join('');

const ALLOWED = {
  'compose.yaml': [
    '      POSTGRES_PASSWORD_FILE: /run/secrets/db-password',
    '      - POSTGRES_PASSWORD_FILE=/run/secrets/db-password',
    '      - secrets:/run/secrets',
    '      - secrets:/app/secrets:ro',
    '      - "secrets:/app/secrets:ro"',
    '      DB_PASSWORD: ${DB_PASSWORD}',
  ],
  'init.sh': [
    'SECRET_DIR=/secrets',
    'password_file=/secrets/db-password',
    'password_file="$SECRET_DIR/db-password"',
    'password_file=${SECRET_DIR}/db-password',
    'DB_PASSWORD=$(head -c 32 /dev/urandom | base64)',
  ],
  'application.yml': [
    '    import: configtree:/app/secrets/',
    '    password: ${db-password}',
    '    password-file: secrets/account-password',
  ],
  'LoginTest.kt': [
    'val passwordFile = "secrets/account-password"',
    'val body = """{"loginId":"member1","password":"$wrongPassword"}"""',
    'val body = """{"loginId":"member1","password":"${account.password}"}"""',
  ],
};

const BLOCKED = {
  'compose.yaml': [
    `      POSTGRES_PASSWORD: ${FAKE}`,
    `      POSTGRES_PASSWORD: /${FAKE}`,
    `      POSTGRES_PASSWORD: \${DB_PASSWORD:-${FAKE}}`,
    `      - POSTGRES_PASSWORD=${FAKE}`,
    `      POSTGRES_PASSWORD_FILE: ${FAKE}`,
    `      - secrets:${FAKE}`,
    `      url: postgres://app:${FAKE}@db/kayak`,
  ],
  'init.sh': [
    `DB_PASSWORD=${FAKE}`,
    `DB_PASSWORD=/run/${FAKE}`,
    `DB_PASSWORD=$PREFIX/${FAKE}`,
    `password_file=${FAKE}`,
  ],
  'LoginTest.kt': [
    `val password = "${FAKE}"`,
    `val body = """{"password":"${FAKE}"}"""`,
    `val passwordFile = "${FAKE}"`,
  ],
};

describe('비밀값 검사', () => {
  let root;
  const scan = (files) => {
    const work = mkdtempSync(join(root, 'repo-'));
    const git = (...args) => assert.equal(spawnSync('git', ['-C', work, ...args]).status, 0);
    git('init', '-q');
    for (const [name, lines] of Object.entries(files)) {
      mkdirSync(dirname(join(work, name)), { recursive: true });
      writeFileSync(join(work, name), `${lines.join('\n')}\n`);
    }
    git('add', '-A');
    return spawnSync('node', [HOOK], { cwd: work, encoding: 'utf8' });
  };

  before(() => { root = mkdtempSync(join(tmpdir(), 'check-secrets-')); });
  after(() => rmSync(root, { recursive: true, force: true }));

  test('파일 경로, 볼륨, 변수 참조는 허용', () => {
    const { status, stderr } = scan(ALLOWED);
    assert.equal(stderr.split('\n').filter((line) => line.startsWith('  - ')).join('\n'), '');
    assert.equal(status, 0);
  });

  test('직접 적은 비밀값은 줄마다 차단하고 값을 출력하지 않음', () => {
    const { status, stderr } = scan(BLOCKED);
    assert.equal(status, 1);
    assert.ok(!stderr.includes(FAKE));
    const found = [...stderr.matchAll(/^ {2}- (.+?):(\d+): /gm)].map(([, file, line]) => `${file}:${line}`);
    const expected = Object.entries(BLOCKED).flatMap(([file, lines]) => lines.map((_, i) => `${file}:${i + 1}`));
    assert.deepEqual(found.sort(), expected.sort());
  });

  test('.env는 막고 .env.example은 허용', () => {
    assert.equal(scan({ '.env': ['A=1'] }).status, 1);
    assert.equal(scan({ '.env.example': ['DB_PASSWORD='] }).status, 0);
  });
});
