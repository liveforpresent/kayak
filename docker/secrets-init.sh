#!/bin/sh
# DB 비밀번호를 무작위로 만들어 secrets 볼륨에 저장한다. 비밀번호는 출력하지 않는다.
set -eu

password_file=/secrets/db-password

if [ -s "$password_file" ]; then
  echo "DB 비밀번호가 이미 있어 그대로 씁니다."
  exit 0
fi

if [ -n "$(ls -A /db)" ]; then
  echo "DB 데이터는 있지만 비밀번호가 없어 시작할 수 없습니다. 새 비밀번호로는 기존 DB에 접속할 수 없습니다." >&2
  echo "모든 데이터를 지우고 초기화하려면 다음을 실행하세요: docker compose down -v" >&2
  exit 1
fi

umask 077
head -c 32 /dev/urandom | od -An -v -tx1 | tr -d ' \n' > "$password_file.tmp"
# api의 실행 사용자만 읽는다. PostgreSQL 이미지는 권한을 낮추기 전에 root로 읽는다.
chown 10001:10001 "$password_file.tmp"
chmod 0400 "$password_file.tmp"
mv "$password_file.tmp" "$password_file"
echo "DB 비밀번호를 만들었습니다."
