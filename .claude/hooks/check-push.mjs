// 실제로 푸시될 ref를 보고 main 직접 푸시와 강제 푸시를 막는다. Git이 표준 입력으로 ref 목록을 전달한다.
import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const PROTECTED_REF = 'refs/heads/main';
const isZero = (oid) => /^0+$/.test(oid);

function findProblem(line) {
  const [, localOid, remoteRef, remoteOid] = line.split(' ');
  if (!remoteOid) throw new Error('ref 목록을 읽을 수 없습니다');
  if (remoteRef === PROTECTED_REF) return `${remoteRef}: main 직접 푸시 금지. 기능 브랜치를 푸시하고 PR을 만드세요.`;
  if (isZero(localOid) || isZero(remoteOid)) return null;
  // 원격 커밋이 로컬 이력에 없으면(원격 커밋을 아직 받지 않은 경우 포함) 이력을 덮어쓰는 푸시다.
  const { status } = spawnSync('git', ['merge-base', '--is-ancestor', remoteOid, localOid], { stdio: 'ignore' });
  return status === 0 ? null : `${remoteRef}: 원격 이력을 덮어쓰는 강제 푸시 금지`;
}

try {
  const problems = readFileSync(0, 'utf8').split('\n').filter(Boolean).map(findProblem).filter(Boolean);
  if (problems.length > 0) {
    console.error(`푸시를 막았습니다.\n${problems.map((p) => `  - ${p}`).join('\n')}`);
    process.exit(1);
  }
} catch (error) {
  console.error(`푸시 검사 실패로 푸시를 막았습니다: ${error.message}`);
  process.exit(1);
}
