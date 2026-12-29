// 스테이징된 변경에서 비밀값을 찾아 커밋을 막는다. 발견한 값 자체는 출력하지 않는다.
// 공개해도 되는 값이면 해당 줄에 secret-scan:allow 주석을 단다.
import { execFileSync } from 'node:child_process';

const FORBIDDEN_FILE = /(^|\/)(\.env(\..+)?|id_(rsa|ed25519|ecdsa)|[^/]+\.(pem|key|p12|pfx|jks))$/i;
const ALLOWED_FILE = /(^|\/)\.env\.example$/i;
const CONFIG_FILE = /(\.(ya?ml|properties|toml|ini|conf|sh|env|example)|(^|\/)Dockerfile[^/]*)$/i;

const TOKEN_RULES = [
  ['개인 키', /-----BEGIN (?:[A-Z]+ )*PRIVATE KEY/],
  ['AWS 액세스 키', /\b(?:AKIA|ASIA)[0-9A-Z]{16}\b/],
  ['GitHub 토큰', /\b(?:gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{50,})/],
  ['Anthropic 또는 OpenAI 키', /\bsk-[A-Za-z0-9_-]{20,}/],
  ['Google API 키', /\bAIza[0-9A-Za-z_-]{35}/],
  ['Slack 토큰', /\bxox[abeoprs]-[A-Za-z0-9-]{10,}/],
  ['JWT', /\beyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}\./],
];

const NAME = '[\\w.-]*(?:password|passwd|pwd|secret|api[_-]?key|access[_-]?key|private[_-]?key|token)[\\w.-]*';
const QUOTED = new RegExp(`(${NAME})["']?\\s*[:=]\\s*(["'])([\\x21-\\x7e]{4,}?)\\2`, 'gi');
const UNQUOTED = new RegExp(`(${NAME})\\s*[:=]\\s*([^\\s"'#][^\\s#]{3,})`, 'gi');
const URL_LOGIN = /\b[a-z][a-z0-9+.-]*:\/\/[^\s:/@]+:([^\s@/]+)@/gi;

// 이름이 file, dir, path로 끝나는 항목은 비밀값이 아니라 비밀값 파일의 위치를 담는다. 값에 /가 있을 때만 경로로 본다.
const PATH_NAME = /(file|dir|path)$/i;
const PATH_VALUE = /^(?=.*\/)(?:(?:\$\w+|\$\{[\w.-]+\}|\.{1,2})?\/)?(?:[\w.-]+\/)*[\w.-]+\/?$/;
const isPath = (name, value) => PATH_NAME.test(name) && PATH_VALUE.test(value);

// compose의 볼륨 연결. 예: - secrets:/app/secrets:ro
const YAML_FILE = /\.ya?ml$/i;
const VOLUME = /^\s*-\s*(["']?)[\w.-]+:\/[\w./-]+(?::r[ow])?\1\s*$/;

// ${NAME}처럼 값이 없는 참조만 허용한다. ${NAME:-기본값}은 기본값을 검사한다.
function isPlaceholder(value) {
  const ref = value.match(/^\$\{[\w.-]+(?::?[-?]?([^}]*))?\}$/);
  if (ref) return !ref[1];
  return /^(\$\w+|\$\(.*|\{\{.*|<.*>|true|false|null|changeme)$/i.test(value);
}

function findSecret(file, line) {
  if (line.includes('secret-scan:allow')) return null;
  for (const [name, pattern] of TOKEN_RULES) if (pattern.test(line)) return name;
  const values = [...line.matchAll(QUOTED)].map((m) => [m[1], m[3]]);
  const isVolume = YAML_FILE.test(file) && VOLUME.test(line);
  if (CONFIG_FILE.test(file) && !isVolume) values.push(...[...line.matchAll(UNQUOTED)].map((m) => [m[1], m[2]]));
  if (values.some(([name, value]) => !isPlaceholder(value) && !isPath(name, value))) return '하드코딩된 비밀번호 또는 키';
  if ([...line.matchAll(URL_LOGIN)].some((m) => !isPlaceholder(m[1]))) return 'URL에 포함된 비밀번호';
  return null;
}

function git(...args) {
  return execFileSync('git', ['-c', 'core.quotepath=false', ...args], {
    encoding: 'utf8',
    maxBuffer: 256 * 1024 * 1024,
  });
}

function scan() {
  const problems = [];
  const files = git('diff', '--cached', '--name-only', '--no-renames', '--diff-filter=AM', '-z');
  for (const file of files.split('\0').filter(Boolean)) {
    if (FORBIDDEN_FILE.test(file) && !ALLOWED_FILE.test(file)) {
      problems.push(`${file}: 커밋할 수 없는 파일`);
      continue;
    }
    const diff = git('diff', '--cached', '-U0', '--no-renames', '--no-color', '--no-ext-diff', '--no-textconv', '--', `:(top,literal)${file}`);
    let lineNumber = 0;
    let inHunk = false;
    for (const line of diff.split('\n')) {
      const hunk = line.match(/^@@ -\S+ \+(\d+)/);
      if (hunk) {
        lineNumber = Number(hunk[1]);
        inHunk = true;
      } else if (inHunk && line.startsWith('+')) {
        const found = findSecret(file, line.slice(1).trimEnd());
        if (found) problems.push(`${file}:${lineNumber}: ${found}`);
        lineNumber++;
      }
    }
  }
  return problems;
}

try {
  const problems = scan();
  if (problems.length > 0) {
    console.error(`비밀값으로 보이는 내용이 있어 커밋을 막았습니다.\n${problems.map((p) => `  - ${p}`).join('\n')}`);
    process.exit(1);
  }
} catch (error) {
  console.error(`비밀값 검사 실패로 커밋을 막았습니다: ${error.message}`);
  process.exit(1);
}
