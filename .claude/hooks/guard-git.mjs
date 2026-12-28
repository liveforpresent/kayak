// PreToolUse 훅: Bash와 PowerShell 명령에서 main 직접 푸시, 강제 푸시, 훅 우회, 금지된 머지를 막는다.
// 명령 문자열만 보므로 변수나 스크립트 파일로 감춘 푸시는 알 수 없다. 그런 푸시는 pre-push 훅이 막는다.
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const PROTECTED = 'main';
const SHELLS = /^(bash|sh|zsh|dash|pwsh|powershell|cmd|eval|iex|invoke-expression|wsl)$/i;
const POWERSHELLS = /^(pwsh|powershell|iex|invoke-expression)$/i;
const GIT_VALUE_OPTIONS = new Set(['-C', '-c', '--git-dir', '--work-tree', '--namespace', '--config-env', '--super-prefix']);
const PUSH_VALUE_OPTIONS = new Set(['-o', '--push-option', '--repo', '--receive-pack', '--exec']);
const COMMIT_VALUE_OPTIONS = new Set([
  '--message', '--file', '--author', '--date', '--template', '--reuse-message', '--reedit-message',
  '--fixup', '--squash', '--trailer', '--cleanup', '--pathspec-from-file',
]);

const programName = (token) => token.split(/[\\/]/).pop().replace(/\.(exe|cmd|bat)$/i, '');
const deny = (reason) => ({ decision: 'deny', reason });
const ask = (reason) => ({ decision: 'ask', reason });

// 히어독과 here-string의 본문은 명령이 아니라 데이터이므로 뺀다.
function stripBodies(source, powershell) {
  const text = source.replace(/\r\n/g, '\n');
  if (powershell) return text.replace(/@(['"])[ \t]*\n[\s\S]*?\n\1@/g, "'text'");
  return text.replace(/<<-?[ \t]*(['"]?)(\w+)\1([^\n]*)\n(?:[\s\S]*?\n)??[ \t]*\2(?![^\s)"'`;])/g, '$3');
}

// 명령을 파이프, &&, 괄호, 명령 치환 단위로 나누고 각각을 토큰 배열로 돌려준다.
export function parseCommands(source, powershell) {
  const text = stripBodies(source, powershell);
  const escape = powershell ? '`' : '\\';
  const commands = [];
  let i = 0;

  function parse(end) {
    let tokens = [];
    let token = null;
    let skipTarget = false;
    const endToken = () => {
      if (token !== null) {
        if (skipTarget) skipTarget = false;
        else tokens.push(token);
      }
      token = null;
    };
    const endCommand = () => {
      endToken();
      skipTarget = false;
      if (tokens.length > 0) commands.push(tokens);
      tokens = [];
    };

    while (i < text.length) {
      const char = text[i];
      if (char === end) {
        i++;
        endCommand();
        return;
      }
      if (char === escape) {
        if (text[i + 1] !== '\n') token = (token ?? '') + (text[i + 1] ?? '');
        i += 2;
      } else if (char === "'") {
        const close = text.indexOf("'", i + 1);
        const stop = close < 0 ? text.length : close;
        token = (token ?? '') + text.slice(i + 1, stop);
        i = stop + 1;
      } else if (char === '"') {
        i++;
        token ??= '';
        while (i < text.length && text[i] !== '"') {
          if (text[i] === escape) {
            token += text[i + 1] ?? '';
            i += 2;
          } else if (text[i] === '$' && text[i + 1] === '(') {
            i += 2;
            parse(')');
            token += '$()';
          } else if (text[i] === '`') {
            i++;
            parse('`');
            token += '$()';
          } else {
            token += text[i++];
          }
        }
        i++;
      } else if (char === '#' && token === null) {
        while (i < text.length && text[i] !== '\n') i++;
      } else if (char === '$' && text[i + 1] === '(') {
        i += 2;
        parse(')');
        token = (token ?? '') + '$()';
      } else if (char === '(' || (char === '`' && !powershell)) {
        i++;
        endCommand();
        parse(char === '(' ? ')' : '`');
      } else if (char === '>' || char === '<') {
        if (token !== null && /^[\d*]$/.test(token)) token = null;
        endToken();
        while (i < text.length && /[<>&|]/.test(text[i])) i++;
        skipTarget = text[i] !== '(';
      } else if (/[;|&\n)]/.test(char) || (powershell && /[{}]/.test(char))) {
        i++;
        endCommand();
      } else if (/\s/.test(char)) {
        i++;
        endToken();
      } else {
        token = (token ?? '') + char;
        i++;
      }
    }
    endCommand();
  }

  parse(null);
  return commands;
}

function currentBranch(cwd, directories) {
  try {
    const dir = resolve(cwd, ...directories);
    return execFileSync('git', ['-C', dir, 'symbolic-ref', '--short', 'HEAD'], {
      encoding: 'utf8',
      stdio: ['ignore', 'pipe', 'ignore'],
    }).trim();
  } catch {
    return null;
  }
}

function checkPush(args, branch) {
  const positional = [];
  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (PUSH_VALUE_OPTIONS.has(arg)) i++;
    else if (/^--for/.test(arg) || /^-[a-zA-Z]*f/.test(arg)) return deny('강제 푸시는 금지되어 있습니다.');
    else if (/^--no-v/.test(arg)) return deny('훅을 건너뛰는 푸시는 금지되어 있습니다.');
    else if (/^--(al|br|m)/.test(arg)) return deny('main까지 포함하는 전체 푸시는 금지되어 있습니다. 기능 브랜치만 지정하세요.');
    else if (!arg.startsWith('-')) positional.push(arg);
  }
  const refspecs = positional.slice(1);
  if (refspecs.some((ref) => ref.startsWith('+'))) return deny('강제 푸시(+refspec)는 금지되어 있습니다.');

  const usesCurrent = refspecs.length === 0 || refspecs.some((ref) => /^(HEAD|@)$/.test(ref));
  const current = usesCurrent ? branch() : undefined;
  if (current === null) return deny('현재 브랜치를 확인할 수 없습니다. 푸시할 기능 브랜치를 직접 지정하세요.');

  const targets = refspecs.map((ref) => (/^(HEAD|@)$/.test(ref) ? current : ref.slice(ref.indexOf(':') + 1)));
  if (refspecs.length === 0) targets.push(current);
  const hitsMain = targets.some((target) => {
    const name = target.replace(/^(refs\/)?heads\//, '');
    return name === PROTECTED || name === '' || name.includes('*');
  });
  return hitsMain ? deny('main 직접 푸시는 금지되어 있습니다. 기능 브랜치를 푸시하고 PR을 만드세요.') : null;
}

function skipsCommitHooks(args) {
  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (arg === '--') return false;
    if (/^--no-veri/.test(arg)) return true;
    if (COMMIT_VALUE_OPTIONS.has(arg)) i++;
    else if (/^-[a-zA-Z]/.test(arg)) {
      // -am "메시지"처럼 묶인 옵션에서 값을 받는 옵션 뒤는 값이다.
      const value = arg.search(/[mFCctSu]/);
      const flags = value < 0 ? arg : arg.slice(0, value);
      if (flags.includes('n')) return true;
      if (value === arg.length - 1 && /[mFCct]$/.test(arg)) i++;
    }
  }
  return false;
}

function changesHooksPath(subcommand, args) {
  if (subcommand !== 'config') return false;
  const key = args.findIndex((arg) => /^core\.hookspath$/i.test(arg));
  if (key < 0) return args.some((arg) => /^(--remove-section|remove-section|--rename-section|rename-section)$/.test(arg)) && args.includes('core');
  if (args.some((arg) => /^(--unset(-all)?|unset)$/.test(arg))) return true;
  if (args.some((arg) => /^(--get(-all)?|get)$/.test(arg))) return false;
  const value = args[key + 1];
  return value !== undefined && value !== '.claude/hooks';
}

function checkGit(tokens, start, state) {
  const directories = [];
  let i = start + 1;
  for (; i < tokens.length && tokens[i].startsWith('-'); i++) {
    if (tokens[i] === '-C') directories.push(tokens[i + 1] ?? '');
    if (GIT_VALUE_OPTIONS.has(tokens[i])) i++;
  }
  const subcommand = tokens[i];
  const args = tokens.slice(i + 1);

  const overridden = [...tokens.slice(0, i)].some((token) => /core\.hookspath/i.test(token));
  if (overridden || changesHooksPath(subcommand, args)) return deny('core.hooksPath를 바꿔 훅을 끄는 것은 금지되어 있습니다.');

  if (subcommand === 'switch' || subcommand === 'checkout') {
    const create = args.findIndex((arg) => /^(-[bBcC]|--create|--force-create|--orphan)$/.test(arg));
    const target = create >= 0 ? args[create + 1] : args.find((arg) => !arg.startsWith('-'));
    if (target) state.branch = target;
    return null;
  }
  if (subcommand === 'commit' && skipsCommitHooks(args)) return deny('훅을 건너뛰는 커밋은 금지되어 있습니다.');
  if (['merge', 'am', 'rebase'].includes(subcommand) && args.some((arg) => /^--no-veri/.test(arg))) {
    return deny('훅을 건너뛰는 명령은 금지되어 있습니다.');
  }
  if (subcommand === 'send-pack') return deny('pre-push 훅을 거치지 않는 푸시는 금지되어 있습니다.');
  if (subcommand === 'push') {
    return checkPush(args, () => state.branch ?? currentBranch(state.cwd, directories));
  }
  return null;
}

function checkGh(tokens, start) {
  const args = tokens.slice(start + 1);
  const words = [];
  for (let i = 0; i < args.length; i++) {
    if (args[i] === '-R' || args[i] === '--repo') i++;
    else if (!args[i].startsWith('-')) words.push(args[i]);
  }
  if (words[0] === 'pr' && words[1] === 'merge') {
    if (args.some((arg) => /^--(squash|rebase)(=|$)/.test(arg) || /^-[a-zA-Z]*[sr]/.test(arg))) {
      return deny('스쿼시와 리베이스 머지는 금지되어 있습니다. --merge를 사용하세요.');
    }
    return ask('PR 머지는 실행할 때마다 사용자의 확인이 필요합니다.');
  }
  if (words[0] === 'api') {
    const text = args.join(' ');
    const writes = /(^|\s)(-X\s*|--method[\s=])(PUT|PATCH|POST|DELETE)\b/i.test(text);
    const merges = (writes && /\/pulls\/[^/\s]+\/merge\b/.test(text)) || /\/merges\b/.test(text) ||
      /\b(mergePullRequest|enablePullRequestAutoMerge|enqueuePullRequest|mergeBranch)\b/.test(text);
    if (merges) return deny('gh api로 머지할 수 없습니다. gh pr merge --merge를 사용하세요.');
    if (writes && /\/git\/refs\/heads\/main\b/.test(text)) return deny('gh api로 main을 직접 바꿀 수 없습니다.');
  }
  return null;
}

// 판정이 여러 개면 deny가 ask보다 우선한다. 문제가 없으면 null을 돌려준다.
export function evaluate(source, { powershell = false, cwd = process.cwd(), branch, depth = 0 } = {}) {
  if (depth > 5) return deny('명령이 너무 깊게 중첩되어 검사할 수 없습니다.');
  const state = { cwd, branch };
  let result = null;
  for (const tokens of parseCommands(source, powershell)) {
    const findings = [];
    if (tokens.some((token) => /^(\$env:)?GIT_CONFIG_\w+=.*hookspath/i.test(token))) {
      findings.push(deny('core.hooksPath를 바꿔 훅을 끄는 것은 금지되어 있습니다.'));
    }
    const git = tokens.findIndex((token) => /^git$/i.test(programName(token)));
    if (git >= 0) findings.push(checkGit(tokens, git, state));
    const gh = tokens.findIndex((token) => /^gh$/i.test(programName(token)));
    if (gh >= 0) findings.push(checkGh(tokens, gh));
    const shell = tokens.findIndex((token) => SHELLS.test(programName(token)));
    if (shell >= 0) {
      const nestedPowershell = POWERSHELLS.test(programName(tokens[shell]));
      for (const token of tokens.slice(shell + 1).filter((value) => /\s/.test(value))) {
        findings.push(evaluate(token, { powershell: nestedPowershell, cwd, branch: state.branch, depth: depth + 1 }));
      }
    }
    for (const finding of findings) {
      if (finding?.decision === 'deny') return finding;
      result ??= finding;
    }
  }
  return result;
}

function main() {
  const input = JSON.parse(readFileSync(0, 'utf8'));
  const command = input.tool_input?.command;
  if (typeof command !== 'string') throw new Error('입력에 명령이 없습니다');
  const result = evaluate(command, { powershell: input.tool_name === 'PowerShell', cwd: input.cwd });
  if (result?.decision === 'deny') {
    console.error(result.reason);
    process.exit(2);
  }
  if (result?.decision === 'ask') {
    console.log(JSON.stringify({
      hookSpecificOutput: {
        hookEventName: 'PreToolUse',
        permissionDecision: 'ask',
        permissionDecisionReason: result.reason,
      },
    }));
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    main();
  } catch (error) {
    // 검사하지 못한 명령을 통과시키지 않는다(종료 코드 2).
    console.error(`명령 검사 실패로 실행을 막았습니다: ${error.message}`);
    process.exit(2);
  }
}
