-- 계정, 예약, 예약 이력의 ID를 UUIDv7로 바꾼다. 새 ID는 애플리케이션이 만든다(docs/adr/0012_APPLICATION_GENERATED_ID.md).
--
-- 이미 저장된 행의 ID는 애플리케이션이 만들 기회가 없으므로 이 변환에서만 DB의 uuidv7()을 쓴다.
-- uuidv7()은 한 연결에서 부른 순서대로 커진다. 이전 ID순으로 불러 생성 순서를 유지하고, 순서가 섞이지 않게 병렬 실행을 끈다.
SET LOCAL max_parallel_workers_per_gather = 0;

CREATE TEMPORARY TABLE member_id_map ON COMMIT DROP AS
    SELECT id AS old_id, uuidv7() AS new_id FROM (SELECT id FROM member ORDER BY id) AS ordered;
CREATE TEMPORARY TABLE booking_id_map ON COMMIT DROP AS
    SELECT id AS old_id, uuidv7() AS new_id FROM (SELECT id FROM booking ORDER BY id) AS ordered;
CREATE TEMPORARY TABLE booking_history_id_map ON COMMIT DROP AS
    SELECT id AS old_id, uuidv7() AS new_id FROM (SELECT id FROM booking_history ORDER BY id) AS ordered;

ALTER TABLE member_id_map ADD PRIMARY KEY (old_id);
ALTER TABLE booking_id_map ADD PRIMARY KEY (old_id);
ALTER TABLE booking_history_id_map ADD PRIMARY KEY (old_id);

-- ALTER COLUMN ... USING에는 하위 쿼리를 쓸 수 없어 함수로 찾는다. 임시 함수라 연결이 끝나면 사라진다.
CREATE FUNCTION pg_temp.new_member_id(bigint) RETURNS uuid LANGUAGE sql STABLE
    AS 'SELECT new_id FROM pg_temp.member_id_map WHERE old_id = $1';
CREATE FUNCTION pg_temp.new_booking_id(bigint) RETURNS uuid LANGUAGE sql STABLE
    AS 'SELECT new_id FROM pg_temp.booking_id_map WHERE old_id = $1';
CREATE FUNCTION pg_temp.new_booking_history_id(bigint) RETURNS uuid LANGUAGE sql STABLE
    AS 'SELECT new_id FROM pg_temp.booking_history_id_map WHERE old_id = $1';

-- 외래 키의 양쪽은 형식이 같아야 하므로 바꾸는 동안 뺀다.
ALTER TABLE booking DROP CONSTRAINT fk_booking_booker;
ALTER TABLE booking_history
    DROP CONSTRAINT fk_booking_history_booking,
    DROP CONSTRAINT fk_booking_history_actor;

ALTER TABLE booking_history ALTER COLUMN id DROP IDENTITY;
DROP SEQUENCE member_id_seq;
DROP SEQUENCE booking_id_seq;

-- 기본 키, EXCLUDE 제약, 인덱스는 PostgreSQL이 새 형식으로 다시 만든다.
ALTER TABLE member
    ALTER COLUMN id TYPE uuid USING pg_temp.new_member_id(id);
ALTER TABLE booking
    ALTER COLUMN id TYPE uuid USING pg_temp.new_booking_id(id),
    ALTER COLUMN booker_id TYPE uuid USING pg_temp.new_member_id(booker_id);
ALTER TABLE booking_history
    ALTER COLUMN id TYPE uuid USING pg_temp.new_booking_history_id(id),
    ALTER COLUMN booking_id TYPE uuid USING pg_temp.new_booking_id(booking_id),
    ALTER COLUMN actor_id TYPE uuid USING pg_temp.new_member_id(actor_id);

ALTER TABLE booking ADD CONSTRAINT fk_booking_booker FOREIGN KEY (booker_id) REFERENCES member;
ALTER TABLE booking_history
    ADD CONSTRAINT fk_booking_history_booking FOREIGN KEY (booking_id) REFERENCES booking,
    ADD CONSTRAINT fk_booking_history_actor FOREIGN KEY (actor_id) REFERENCES member;
