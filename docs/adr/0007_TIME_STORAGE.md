# 0007. 시간의 표현과 저장

- **상태:** 승인 (2026-12-29)
- **범위:** api
- **관련 규칙:** BR-07, BR-10, BR-15, BR-16, BR-17, BR-27, BR-44

## 배경

규칙은 한국 시간으로 쓰여 있고 서버의 기본 시간대는 UTC일 수 있다(TC-08). 운영시간에는 24:00과 `null`이 있다.

## 결정

- 시점은 `java.time.Instant`로 통일하고 DB에는 `timestamptz`로 저장한다. `kotlin.time.Instant`는 쓰지 않는다. JPA와 Jackson의 변환을 하나로 유지한다.
- 날짜와 시각이 필요한 규칙(BR-15~17, BR-44)에서만 `Asia/Seoul`로 바꾼다. 시간대는 booking 도메인의 상수 하나로 두고 서버 기본값을 쓰지 않는다.
- API는 시간대가 있는 ISO 8601을 쓴다. 예: `2027-01-05T10:00:00+09:00`. 시간대가 없거나 연도가 네 자리를 넘으면 400이다. 자정은 다음 날 `00:00`으로 받고 `24:00`은 받지 않는다. 장소 일정의 기간(BR-44)만 시각이 아니라 한국 날짜로 받는다. 예: `2027-01-05`.
- 현재 시각은 `Clock`을 주입받아 마지막 잠금을 얻은 뒤 한 번만 읽는다. 판단에는 초 미만을 버린 값을, 생성 시각과 이력에는 원래 값을 쓴다. 그래야 같은 초에 신청해도 순서가 남는다(BR-28).
- 운영시간은 자정부터의 분으로 `open_minute`, `close_minute`에 저장한다. 24:00은 1440이고, JSON이 `null`이면 둘 다 `NULL`이다. 0~1440과 `NULL`은 규칙에서 똑같이 24시간으로 보지만, 이력에 관리자가 입력한 값이 남도록 바꾸지 않고 저장한다.
- 다음을 DB 제약으로도 보장한다.

  ```sql
  CHECK ((open_minute IS NULL AND close_minute IS NULL)
      OR (open_minute IS NOT NULL AND close_minute IS NOT NULL
          AND open_minute >= 0 AND close_minute <= 1440 AND open_minute < close_minute))
  ```

  `IS NOT NULL`을 빼면 한쪽만 `NULL`일 때 결과가 `NULL`이 되어 제약을 통과한다.

## 버린 대안

- **`timestamp`와 `LocalDateTime`:** 문서와 모양이 같지만 시간대 정보가 없어 UTC 서버에서 틀리기 쉽다.
- **날짜와 분:** 30분 단위는 표현하기 쉽지만 자정을 넘는 예약(TC-06)의 비교가 복잡하다.
- **운영시간을 `time`으로 저장:** PostgreSQL은 24:00을 저장하지만 `LocalTime`이 표현하지 못한다.

## 감수할 단점

- DB를 직접 조회하면 접속 시간대에 따라 시각이 다르게 보인다.
- 서버 시계가 뒤로 조정되면 처리 순서와 시각의 순서가 달라질 수 있다.
