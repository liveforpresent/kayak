# 유스케이스와 API

무엇을 만들고 어떤 순서로 구현하는지 정한다. 규칙은 [DOMAIN_RULES.md](../../docs/DOMAIN_RULES.md), 구조와 흐름은 [ARCHITECTURE.md](ARCHITECTURE.md)가 원본이며, 여기에는 번호만 적는다.
요청과 응답의 필드는 코드에서 생성한 OpenAPI를 본다.

**중요도**는 없을 때의 영향, **순서**는 [4장](#4-구현-순서)의 묶음 번호다. 모두 REQ를 채우는 데 필요하며, 중요도가 낮다는 것은 나중에 만들어도 된다는 뜻이다.

| 중요도 | 기준 |
|---|---|
| 상 | 핵심 흐름(탐색, 신청, 변경, 취소, 승인)이 끊긴다 |
| 중 | 핵심 흐름은 동작하지만 운영이나 예외 처리가 빠진다 |
| 하 | 확인을 돕는 조회다. 다른 기능을 막지 않는다 |

## 1. 유스케이스

권한의 "관리자(타인)"은 타인의 예약에만 쓸 수 있다는 뜻이다.

| 번호 | 이름 | 코드 이름 | 모듈 | 구분 | 권한 | REQ | BR | 중요도 | 순서 |
|---|---|---|---|---|---|---|---|---|---|
| UC-01 | 로그인 | `login` | member | 처리 | 누구나 | REQ-01 | BR-01 | 상 | 2 |
| UC-02 | 로그아웃 | `logout` | member | 처리 | 로그인 | REQ-01 | BR-01 | 중 | 2 |
| UC-03 | 로그인한 사용자 확인 | `getCurrentMember` | member | 조회 | 로그인 | REQ-01, REQ-11 | BR-01 | 중 | 2 |
| UC-04 | 예약 신청 | `createBooking` | booking | 처리 | 로그인 | REQ-04, REQ-10, REQ-12 | BR-01, BR-02, BR-10~23, BR-27, BR-37, BR-41 | 상 | 4 |
| UC-05 | 예약 변경 | `changeBooking` | booking | 처리 | 예약자 | REQ-06, REQ-12 | BR-03, BR-10~13, BR-15~23, BR-27, BR-29~33, BR-38, BR-41, BR-42 | 상 | 8 |
| UC-06 | 본인 취소 | `cancelBooking` | booking | 처리 | 예약자 | REQ-07 | BR-10, BR-27, BR-34, BR-41 | 상 | 7 |
| UC-07 | 조기 반납 | `returnBookingEarly` | booking | 처리 | 예약자 | REQ-07 | BR-10, BR-35 | 중 | 7 |
| UC-08 | 승인 | `approveBooking` | booking | 처리 | 관리자(타인) | REQ-08, REQ-12 | BR-10, BR-24, BR-25, BR-27, BR-37, BR-41, BR-42 | 상 | 6 |
| UC-09 | 거절 | `rejectBooking` | booking | 처리 | 관리자(타인) | REQ-08 | BR-10, BR-26, BR-27, BR-42 | 상 | 6 |
| UC-10 | 관리자 취소 | `cancelBookingByAdmin` | booking | 처리 | 관리자(타인) | REQ-09, REQ-11 | BR-03, BR-10, BR-36, BR-42 | 중 | 7 |
| UC-11 | 조기 종료 | `endBookingEarly` | booking | 처리 | 관리자(타인) | REQ-09, REQ-11 | BR-03, BR-10, BR-35, BR-36, BR-42 | 중 | 7 |
| UC-12 | 장소 탐색 | `searchPlaces` | place | 조회 | 로그인 | REQ-03 | BR-05 | 상 | 3 |
| UC-13 | 빈 장소 검색 | `searchAvailablePlaces` | booking | 조회 | 로그인 | REQ-03 | BR-05, BR-11~19, BR-22, BR-27, BR-37 | 중 | 5 |
| UC-14 | 장소 일정 | `getPlaceSchedule` | booking | 조회 | 로그인 | REQ-03, REQ-05, REQ-11 | BR-04, BR-05, BR-27, BR-39, BR-44 | 상 | 5 |
| UC-15 | 내 예약 | `listMyBookings` | booking | 조회 | 로그인 | REQ-05 | BR-27, BR-39, BR-40, BR-45, BR-46 | 상 | 4 |
| UC-16 | 예약 상세 | `getBooking` | booking | 조회 | 예약자, 관리자 | REQ-05, REQ-11 | BR-04, BR-27, BR-39, BR-42, BR-43 | 하 | 10 |
| UC-17 | 예약 이력 | `getBookingHistory` | booking | 조회 | 예약자, 관리자 | REQ-05, REQ-11 | BR-40, BR-43 | 하 | 10 |
| UC-18 | 승인 대기 목록 | `listPendingBookings` | booking | 조회 | 관리자 | REQ-08 | BR-27, BR-28, BR-46 | 상 | 6 |
| UC-19 | 점검 영향 예약 | `listAffectedBookings` | booking | 조회 | 관리자 | REQ-09, REQ-11 | BR-27, BR-37, BR-39, BR-46, BR-47 | 중 | 9 |
| UC-20 | 장소 설정 변경 | `changePlaceSettings` | place | 처리 | 관리자 | REQ-09, REQ-12 | BR-07, BR-08, BR-09, BR-37, BR-42 | 중 | 9 |
| UC-21 | 장소 설정 이력 | `getPlaceHistory` | place | 조회 | 관리자 | REQ-09, REQ-11 | BR-08, BR-40 | 하 | 9 |
| UC-22 | 초기 계정 추가 | `addInitialMembers` | member | 내부 | 시작할 때 | REQ-01, REQ-14 | BR-01 | 상 | 2 |
| UC-23 | 장소 JSON 불러오기 | `importPlaces` | place | 내부 | 시작할 때 | REQ-02, REQ-12, REQ-14 | BR-06, BR-07 | 상 | 3 |
| UC-24 | 승인 대기 만료 정리 | `expirePendingBookings` | booking | 내부 | 1분마다 | REQ-08, REQ-12 | BR-27, BR-40 | 중 | 6 |
| UC-25 | 신청할 수 있는 시간 | `searchAvailableTimes` | booking | 조회 | 로그인 | REQ-03 | BR-04, BR-10~21, BR-27, BR-37, BR-48 | 중 | 13 |

- 시간대를 지정한 검색은 예약 현황이 필요해 booking이 맡는다(UC-13). place는 booking을 참조할 수 없다.
- 관리자는 거절, 취소, 만료된 타인 예약과 그 이력(UC-17)을 장소 일정(UC-14)의 별도 조건으로 찾는다(BR-44).
- 예약 상세(UC-16)는 버전 불일치로 실패한 뒤 그 예약의 최신 내용과 버전을 다시 가져올 때 쓴다(BR-42, BR-43).
- 다음은 따로 유스케이스로 두지 않는다.
  - 이용 중과 종료: 저장하지 않고 계산한다(BR-39).
  - 신청과 변경 중의 만료 저장: UC-04, UC-05의 일부다([ADR 0004](../../docs/adr/0004_PENDING_EXPIRATION.md)).
  - 점검 전환: 장소 설정 변경(UC-20)의 일부다(BR-08).

## 2. API

- 로그인은 폼 형식(`application/x-www-form-urlencoded`)의 `username`과 `password`로 받는다. Spring Security가 처리하므로 OpenAPI에 나오지 않는다. 나머지 요청의 본문은 JSON이다.
- `GET /api/auth/me`는 ID, 이름, 역할만 응답한다.
- `GET /api/places`는 결과를 ID순으로 응답한다. 빈 조건(`building=`)은 지정하지 않은 것으로 보고, 장비를 여러 개 고를 때는 `amenities`를 여러 번 보내거나 쉼표로 잇는다. 설정을 바꿀 때 보낼 `version`은 관리자에게만 주고 구성원에게는 `null`이다.
- 요청 본문의 자료형은 고쳐 받지 않는다. 인원 `6.5`와 `"6"`, 숫자로 보낸 제목과 시각은 400이다. 시각의 형식은 [ADR 0007](../../docs/adr/0007_TIME_STORAGE.md)에 있다.
- 응답의 예약 `status`는 저장된 상태가 아니라 조회 시각까지 고려한 상태다(BR-27, BR-39).
- `GET /api/bookings/me`는 `period`(`UPCOMING`, `PAST`), `page`(0부터), `size`를 받는다. 보내지 않거나 비우면 예정의 첫 페이지다. 마지막을 넘은 페이지는 오류가 아니라 빈 목록과 전체 건수(`totalCount`)로 응답한다.
- `GET /api/bookings/me`의 `reason`은 관리자가 거절, 취소, 조기 종료하며 남긴 사유이고 없으면 `null`이다. 취소된 예약에 사유가 있으면 관리자가 취소한 것이다. `earlyEnd`는 조기 반납이면 `RETURN_EARLY`, 조기 종료면 `END_EARLY`, 일찍 끝나지 않았으면 `null`이다.
- `GET /api/bookings/{id}`는 `GET /api/bookings/me`의 항목에 `bookerName`과 `bookedByMe`를 더해 응답한다.
- `GET /api/bookings/{id}/history`는 페이지를 나누지 않고 최신순으로 모두 응답한다. 시각이 같으면 나중에 바꾼 것이 앞에 온다. `before`와 `after`에는 바뀐 항목만 있고, 옮긴 장소는 ID로, 예약 시각은 다른 응답과 같은 한국 시간으로 준다. `actorName`이 `null`이면 시스템이 만료한 것이며, 만료는 저장된 뒤에 나타난다(BR-40). 신청은 이력에 없고 예약 상세의 `createdAt`으로 확인한다([ADR 0010](../../docs/adr/0010_HISTORY_STORAGE.md)).
- `GET /api/admin/bookings/pending`은 `page`와 `size`를 `GET /api/bookings/me`와 같게 받는다. `bookedByMe`가 `true`인 예약은 조회한 관리자의 예약이라 승인도 거절도 할 수 없다(BR-24, BR-26).
- `POST /api/bookings/{id}/change`는 바꾸지 않을 항목도 지금 값으로 모두 받고, `POST /api/bookings`와 같은 항목을 응답한다. 값이 모두 같으면 버전이 그대로다(BR-33). `reapprovalConfirmed`를 보내지 않으면 안내를 확인하지 않은 것으로 본다(BR-31).
- 승인, 거절, 취소는 예약 ID, 바뀐 상태, 새 버전만 응답한다. 조기 반납과 조기 종료는 앞당긴 종료 시각 `endAt`도 응답한다. 본인 취소와 조기 반납은 요청 본문을 받지 않는다. 형식이 틀린 예약 ID는 400, 형식은 맞지만 없는 ID는 404다.
- `GET /api/places/available`은 `startAt`과 `endAt`을 반드시 받고, 나머지 조건과 응답 항목은 `version`이 없는 것만 빼면 `GET /api/places`와 같다. 지난 시각처럼 예약할 수 있는 장소가 없을 뿐이면 오류가 아니라 빈 목록이다. 쿼리의 `+`는 공백으로 읽히므로 `+09:00`은 `%2B09:00`으로 보낸다.
- `GET /api/places/{id}/available-times`는 한국 날짜 `date`와 이용 시간 `durationMinutes`(분)를 반드시 받는다. 시작 시각이 그 날짜인 시간만 빠른 순으로 `times`에 담고, 없으면 빈 목록이다. `checkedAt`은 판단한 시각이며 `startAt`이 이보다 늦지 않으면 즉시 이용(BR-14)이다. 결과는 참고용이고 신청할 때 다시 검사한다.
- `GET /api/places/{id}/schedule`은 한국 날짜 `startDate`, `endDate`와 관리자만 쓰는 `includeInactive`(거절, 취소, 만료 포함)를 받는다. 예약마다 시간과 예약자 이름을 주고, 예약 ID와 내용, 상태, 버전은 `details`에 담는다. 구성원이 보는 타인의 예약은 `details`가 `null`이다(BR-04).
- `PUT /api/admin/places/{id}/settings`는 바꾸지 않을 항목도 모두 받는다. `operatingHours`의 `null`은 24시간, `maxBookingMinutes`의 `null`은 제한 없음이므로, 빠뜨린 항목은 `null`로 보지 않고 400으로 거절한다. 저장한 설정과 버전을 응답하며, 값이 모두 같으면 버전이 그대로다(BR-08).
- `GET /api/admin/places/{id}/history`는 페이지를 나누지 않고 최신순으로 모두 응답한다. 시각이 같으면 나중에 바꾼 것이 앞에 온다. `before`와 `after`에는 바뀐 항목만 있다.
- `GET /api/admin/places/{id}/affected-bookings`는 `page`와 `size`를 `GET /api/bookings/me`와 같게 받는다. `bookedByMe`가 `true`이면 조회한 관리자의 예약이라 관리자 기능으로 처리할 수 없다(BR-26, BR-36).
- 관리자 전용 API는 `/api/admin` 아래에 둔다. 장소 일정의 `includeInactive`만 예외다. 권한은 경로가 아니라 application에서 확인한다([ARCHITECTURE.md 8장](ARCHITECTURE.md#8-인증과-인가)).
- 예약의 상태나 내용을 바꾸는 행위는 `POST /{id}/<행위>`로 쓴다. 장소 설정은 설정 전체를 저장하므로 `PUT`을 쓴다.
- 버전은 `expectedVersion`이다. 대상과 전달 방식은 [ARCHITECTURE.md 7장](ARCHITECTURE.md#7-화면과-현재-내용의-일치-확인)에 있다.

| 메서드와 경로 | UC | 성공 | 버전 | 중요도 | 순서 |
|---|---|---|---|---|---|
| `POST /api/auth/login` | UC-01 | 204 | - | 상 | 2 |
| `POST /api/auth/logout` | UC-02 | 204 | - | 중 | 2 |
| `GET /api/auth/me` | UC-03 | 200 | - | 중 | 2 |
| `GET /api/places` | UC-12 | 200 | - | 상 | 3 |
| `GET /api/places/available` | UC-13 | 200 | - | 중 | 5 |
| `GET /api/places/{id}/available-times` | UC-25 | 200 | - | 중 | 13 |
| `GET /api/places/{id}/schedule` | UC-14 | 200 | - | 상 | 5 |
| `POST /api/bookings` | UC-04 | 201 | - | 상 | 4 |
| `GET /api/bookings/me` | UC-15 | 200 | - | 상 | 4 |
| `GET /api/bookings/{id}` | UC-16 | 200 | - | 하 | 10 |
| `GET /api/bookings/{id}/history` | UC-17 | 200 | - | 하 | 10 |
| `POST /api/bookings/{id}/change` | UC-05 | 200 | 필수 | 상 | 8 |
| `POST /api/bookings/{id}/cancel` | UC-06 | 200 | - | 상 | 7 |
| `POST /api/bookings/{id}/return-early` | UC-07 | 200 | - | 중 | 7 |
| `GET /api/admin/bookings/pending` | UC-18 | 200 | - | 상 | 6 |
| `POST /api/admin/bookings/{id}/approve` | UC-08 | 200 | 필수 | 상 | 6 |
| `POST /api/admin/bookings/{id}/reject` | UC-09 | 200 | 필수 | 상 | 6 |
| `POST /api/admin/bookings/{id}/cancel` | UC-10 | 200 | 필수 | 중 | 7 |
| `POST /api/admin/bookings/{id}/end-early` | UC-11 | 200 | 필수 | 중 | 7 |
| `PUT /api/admin/places/{id}/settings` | UC-20 | 200 | 필수 | 중 | 9 |
| `GET /api/admin/places/{id}/history` | UC-21 | 200 | - | 하 | 9 |
| `GET /api/admin/places/{id}/affected-bookings` | UC-19 | 200 | - | 중 | 9 |

## 3. 오류

### 기준

- **403과 404:** 있는 예약이나 장소에 권한이 없으면 403, 없는 ID면 404다. 타인 예약도 404로 숨기지 않고 403으로 응답한다. 이유와 응답에 넣지 않을 내용은 BR-43에 있다.
- **400과 422:** 형식이 틀렸거나 필수값이 비었으면 400, 형식은 맞지만 규칙을 어긴 값이면 422다. 조회 한도(일정 기간, 페이지 크기)를 넘은 요청은 400이다. 빈 로그인 ID나 비밀번호는 400이 아니라 로그인 실패(401)다.
- **로그인하지 않은 요청:** 상태 확인과 로그인을 뺀 모든 경로가 401이다. 없는 경로도 같다.
- **없는 경로, 지원하지 않는 메서드와 본문 형식:** Spring의 404, 405, 406, 415를 `code` 없이 그대로 응답한다. 화면이 구분해서 처리할 오류가 아니다.
- **확인 순서:** 여러 이유로 실패하면 먼저 걸린 것 하나로 응답한다.
  CSRF → 로그인 → 입력 형식 → 관리자 역할 → 대상 존재 → 본인 여부 → 버전 → 상태 → 그 밖의 규칙 → 재승인 안내
  예약을 바꿀 때는 옮겨 갈 장소가 있는지도 "대상 존재"에서 확인한다.
  신청, 변경, 승인, 장소 설정 변경은 관리자 역할보다 동시 처리 한도를 먼저 확인한다. 한도를 넘으면 권한이 없는 요청도 503이다([ADR 0013](../../docs/adr/0013_LIMITED_CONCURRENCY.md)).
- **그 밖의 규칙의 순서:** 점검(BR-37) → 30분 단위(BR-11) → 시작 시각(BR-13, BR-14) → 예약 가능 기간(BR-15) → 운영시간(BR-16, BR-17) → 최대 시간(BR-18, BR-19) → 정원(BR-22) → 본인 예약과 겹침(BR-21, 같은 장소면 BR-12) → 타인 예약과 장소 겹침(BR-12) → 연속 예약 합산(BR-20)
  본인 예약을 먼저 확인해야 저장된 신청을 다시 보낸 사람이 다른 사람에게 자리를 뺏긴 것으로 오해하지 않는다.

### 오류 코드

| 코드 | HTTP | 발생 조건 | BR |
|---|---|---|---|
| `INVALID_REQUEST` | 400 | 형식 오류, 필수값 누락. 빈 제목·목적·사유, 너무 긴 제목·목적·사유, 형식이 틀린 예약 ID, 빠진 `expectedVersion`, 빠졌거나 자료형이 다른 장소 설정, 시작일과 종료일 중 하나만 보낸 일정 조회, 시작이나 종료가 없는 빈 장소 검색, 날짜나 이용 시간이 없는 신청할 수 있는 시간 조회, 1명 미만의 탐색 인원, NUL 문자가 있는 탐색 조건, 음수 페이지, 1건 미만의 페이지 크기 포함 | BR-05, BR-08, BR-23, BR-26, BR-36, BR-42, BR-44, BR-46, BR-48 |
| `QUERY_LIMIT_EXCEEDED` | 400 | 장소 일정의 기간이나 한 페이지의 건수가 최대를 넘음 | BR-44, BR-46 |
| `UNAUTHENTICATED` | 401 | 로그인하지 않음 | BR-01 |
| `LOGIN_FAILED` | 401 | 로그인 ID나 비밀번호가 틀리거나 비어 있음. 이유를 구분하지 않는다 | BR-01 |
| `CSRF_TOKEN_INVALID` | 403 | CSRF 토큰이 없거나 틀림 | - |
| `ADMIN_REQUIRED` | 403 | 구성원이 관리자 기능을 요청. 장소 일정의 관리자 전용 조건 포함 | BR-08, BR-24, BR-26, BR-28, BR-36, BR-40, BR-44, BR-47 |
| `NOT_BOOKER` | 403 | 예약자만 할 수 있는 일을 타인이 요청. 구성원의 타인 예약 상세와 이력 조회 포함 | BR-03, BR-04, BR-29, BR-34, BR-35, BR-40, BR-43 |
| `OWN_BOOKING_NOT_ALLOWED` | 403 | 관리자가 본인 예약을 승인, 거절, 관리자 취소, 조기 종료 | BR-24, BR-26, BR-36 |
| `BOOKING_NOT_FOUND` | 404 | 없는 예약 ID | - |
| `PLACE_NOT_FOUND` | 404 | 없는 장소 ID | - |
| `PLACE_TIME_OVERLAP` | 409 | 같은 장소의 타인 예약과 겹침 | BR-12, BR-31 |
| `BOOKER_TIME_OVERLAP` | 409 | 예약자의 다른 예약과 겹침. 같은 장소의 예약과 타인 예약까지 함께 겹친 경우 포함 | BR-12, BR-21 |
| `VERSION_MISMATCH` | 409 | 본 뒤로 대상이 바뀜 | BR-42 |
| `INVALID_BOOKING_STATUS` | 409 | 현재 상태에서 할 수 없는 일(상태 전이표의 ✕) | BR-25~27, BR-29, BR-34~36, BR-39 |
| `REAPPROVAL_NOT_CONFIRMED` | 409 | 재승인이 필요한데 안내를 확인하지 않음 | BR-31 |
| `INVALID_BOOKING_TIME` | 422 | 30분 경계나 최소 길이를 어김 | BR-11, BR-48 |
| `START_TIME_PASSED` | 422 | 시작 시각이 지났고 즉시 이용도 아님 | BR-13, BR-14 |
| `BOOKING_WINDOW_EXCEEDED` | 422 | 예약 가능 기간을 넘음 | BR-15, BR-48 |
| `OUTSIDE_OPERATING_HOURS` | 422 | 운영시간을 벗어나거나 자정을 넘을 수 없음 | BR-16, BR-17 |
| `MAX_DURATION_EXCEEDED` | 422 | 예약 하나가 최대 시간을 넘음 | BR-18, BR-19, BR-48 |
| `CONSECUTIVE_DURATION_EXCEEDED` | 422 | 이어진 예약의 합계가 최대 시간을 넘음 | BR-20 |
| `ATTENDEE_COUNT_OUT_OF_RANGE` | 422 | 인원이 1명 미만이거나 정원을 넘음 | BR-22 |
| `PLACE_IN_MAINTENANCE` | 422 | 점검 중이라 할 수 없는 신청, 승인, 변경, 신청할 수 있는 시간 조회 | BR-25, BR-37, BR-38, BR-48 |
| `END_TIME_UNCHANGED` | 422 | 조기 반납이나 조기 종료를 해도 종료 시각이 같음 | BR-35, BR-36 |
| `INVALID_PLACE_SETTINGS` | 422 | 장소 설정값이 검증 기준을 어김. 모르는 상태와 잘못된 시각 형식 포함 | BR-07, BR-08 |
| `INVALID_SEARCH_PERIOD` | 422 | 검색 시간대나 일정 기간의 종료가 시작보다 빠름 | BR-05, BR-44 |
| `INTERNAL_ERROR` | 500 | 예상하지 못한 오류. 원인은 로그에만 남긴다 | - |
| `TEMPORARILY_UNAVAILABLE` | 503 | 교착, 잠금 대기 초과, 동시 처리 한도 초과, DB 연결 대기 초과, 쿼리 시간 초과 | BR-41 |

## 4. 구현 순서

앞 묶음이 끝나면 다음 묶음을 시작한다. 묶음 하나가 브랜치와 PR 하나다. 4번만 잠금과 동시성을 따로 검토하도록 신청과 내 예약을 PR 둘로 나눈다. INF 번호는 [TEST_PLAN.md의 기반 확인](TEST_PLAN.md#기반-확인)이다.

| 순서 | 묶음 | UC | 브랜치 | 이 순서인 이유 | 함께 확인 |
|---|---|---|---|---|---|
| 1 | 뼈대와 compose | 없음 | `chore/skeleton` | 아키텍처 검사, CI, 실행 환경을 첫 기능보다 먼저 만들어 이후의 모든 PR에서 전체 테스트와 이미지 빌드를 확인한다 | INF-01, INF-04(DB 비밀번호) |
| 2 | 계정과 로그인 | UC-22, UC-01, UC-02, UC-03 | `feat/member-auth` | 모든 기능에 로그인이 필요하다 | INF-03, INF-04(계정 비밀번호), INF-05(로그인, 로그아웃) |
| 3 | 장소 불러오기와 탐색 | UC-23, UC-12 | `feat/place-search` | 예약하려면 장소가 있어야 한다 | INF-03 |
| 4 | 예약 신청 | UC-04, UC-15 | `feat/booking-create`(UC-04), `feat/booking-list`(UC-15) | 시간 규칙, 잠금, 이력 저장의 바탕이 된다 | INF-02, INF-03, INF-05(신청), INF-06(만료 저장) |
| 5 | 예약 현황 | UC-14, UC-13 | `feat/booking-schedule` | 탐색에서 신청까지의 흐름을 완성한다 | |
| 6 | 승인 | UC-18, UC-08, UC-09, UC-24 | `feat/booking-approval` | 승인 대기 예약을 끝까지 처리한다 | |
| 7 | 취소와 조기 종료 | UC-06, UC-07, UC-10, UC-11 | `feat/booking-cancel` | 종료 시각 계산을 함께 쓴다 | |
| 8 | 예약 변경 | UC-05 | `feat/booking-change` | 신청의 검사와 승인의 상태 전이를 모두 쓴다 | |
| 9 | 장소 운영 | UC-20, UC-21, UC-19 | `feat/place-settings` | 영향받는 예약을 처리할 6, 7번 기능이 먼저 필요하다 | INF-06(장소) |
| 10 | 예약 상세와 이력 | UC-16, UC-17 | `feat/booking-detail` | 처리 결과와 사유는 "내 예약"에서 이미 볼 수 있다 | |
| 11 | 화면 | 없음 | `feat/web-core` | API가 정해진 뒤 핵심 흐름만 만든다(REQ-16). 1번에서 만든 `web`에 업무 화면을 더한다 | |
| 12 | README 마무리 | 없음 | `docs/readme` | 새로 클론해 적힌 명령대로 실행하며 REQ-13과 REQ-14를 확인한다 | INF-04 |
| 13 | 신청할 수 있는 시간 | UC-25 | `feat/available-times` | 겹침과 합산의 판단을 신청과 함께 쓰므로 신청 규칙이 완성된 뒤에 만든다 | |

- 1번은 업무 기능 없이 실행되는 것까지 만든다. compose에는 DB 비밀번호만 만드는 `secrets-init`, `db`, `api`와 api 상태만 보여주는 `web`을 두고, README에는 실행과 테스트 방법을 적는다. 계정 비밀번호는 2번에서 추가한다.
- OpenAPI 생성(springdoc)은 3번에서 추가한다. 2번에는 명세에 나올 API가 `GET /api/auth/me`뿐이다.
- 이력 저장은 조회(UC-17, UC-21)보다 먼저, 내용을 바꾸는 기능과 함께 만든다([ADR 0010](../../docs/adr/0010_HISTORY_STORAGE.md)).
- 뒤 묶음의 기능이 있어야 하는 반례는 그 묶음에서 확인한다. 예: TC-30은 7번, TC-18의 인원 변경은 9번.
