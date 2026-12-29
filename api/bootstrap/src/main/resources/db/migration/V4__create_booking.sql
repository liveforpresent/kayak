CREATE TABLE booking (
    id              bigint PRIMARY KEY,
    place_id        text NOT NULL CONSTRAINT fk_booking_place REFERENCES place,
    booker_id       bigint NOT NULL CONSTRAINT fk_booking_booker REFERENCES member,
    start_at        timestamptz NOT NULL,
    end_at          timestamptz NOT NULL,
    original_end_at timestamptz NOT NULL,
    title           text NOT NULL,
    purpose         text NOT NULL,
    attendee_count  int NOT NULL CONSTRAINT ck_booking_attendee_count CHECK (attendee_count >= 1),
    status          text NOT NULL
        CONSTRAINT ck_booking_status CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED', 'CANCELLED', 'EXPIRED')),
    created_at      timestamptz NOT NULL,
    version         bigint NOT NULL,
    CONSTRAINT ck_booking_period CHECK (start_at < end_at),
    CONSTRAINT ck_booking_original_end CHECK (end_at <= original_end_at),
    -- 잠금과 사전 검사를 통과한 겹침을 마지막으로 막는다(docs/adr/0003_BOOKING_CONCURRENCY.md).
    CONSTRAINT ex_booking_place EXCLUDE USING gist
        (place_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status IN ('PENDING', 'CONFIRMED')),
    CONSTRAINT ex_booking_booker EXCLUDE USING gist
        (booker_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status IN ('PENDING', 'CONFIRMED'))
);

CREATE SEQUENCE booking_id_seq OWNED BY booking.id;

-- 만료 정리와 승인 대기 목록이 쓴다.
CREATE INDEX ix_booking_status_start_at ON booking (status, start_at);

CREATE TABLE booking_history (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id  bigint NOT NULL CONSTRAINT fk_booking_history_booking REFERENCES booking,
    -- NULL이면 시스템이 처리했다.
    actor_id    bigint CONSTRAINT fk_booking_history_actor REFERENCES member,
    action      text NOT NULL,
    reason      text,
    before      jsonb NOT NULL,
    after       jsonb NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX ix_booking_history_booking_id ON booking_history (booking_id);
