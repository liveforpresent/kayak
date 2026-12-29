#!/bin/sh
# DB와 초기 계정의 비밀번호를 무작위로 만들어 secrets 볼륨에 저장한다. 비밀번호는 출력하지 않는다.
set -eu

# $1: 파일 이름, $2: 무작위 바이트 수
create_if_missing() {
  file="/secrets/$1"
  if [ -s "$file" ]; then
    echo "$1: 이미 있어 그대로 씁니다."
    return
  fi
  head -c "$2" /dev/urandom | od -An -v -tx1 | tr -d ' \n' > "$file.tmp"
  # api의 실행 사용자만 읽는다. PostgreSQL 이미지는 권한을 낮추기 전에 root로 읽는다.
  chown 10001:10001 "$file.tmp"
  chmod 0400 "$file.tmp"
  mv "$file.tmp" "$file"
  echo "$1: 새로 만들었습니다."
}

if [ ! -s /secrets/db-password ] && [ -n "$(ls -A /db)" ]; then
  echo "DB 데이터는 있지만 비밀번호가 없어 시작할 수 없습니다. 새 비밀번호로는 기존 DB에 접속할 수 없습니다." >&2
  echo "모든 데이터를 지우고 초기화하려면 다음을 실행하세요: docker compose down -v" >&2
  exit 1
fi

umask 077
create_if_missing db-password 32
create_if_missing account-password 16
