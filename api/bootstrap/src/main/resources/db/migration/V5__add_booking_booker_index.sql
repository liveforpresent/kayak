-- "내 예약"은 모든 상태를 읽으므로 승인 대기와 확정만 담는 ex_booking_booker의 인덱스를 쓸 수 없다.
CREATE INDEX ix_booking_booker_id_start_at ON booking (booker_id, start_at, id);
