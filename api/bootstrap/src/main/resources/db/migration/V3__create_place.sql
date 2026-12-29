CREATE TABLE place (
    id                  text PRIMARY KEY,
    name                text NOT NULL,
    building            text NOT NULL,
    floor               int NOT NULL,
    capacity            int NOT NULL CONSTRAINT ck_place_capacity CHECK (capacity >= 1),
    amenities           text[] NOT NULL,
    -- 자정부터의 분. 24:00은 1440이고, 둘 다 NULL이면 24시간이다(docs/adr/0007_TIME_STORAGE.md).
    open_minute         int,
    close_minute        int,
    max_booking_minutes int CONSTRAINT ck_place_max_booking_minutes CHECK (max_booking_minutes >= 30),
    requires_approval   boolean NOT NULL,
    status              text NOT NULL CONSTRAINT ck_place_status CHECK (status IN ('ACTIVE', 'MAINTENANCE')),
    note                text,
    version             bigint NOT NULL,
    CONSTRAINT ck_place_operating_hours CHECK (
        (open_minute IS NULL AND close_minute IS NULL)
        OR (open_minute IS NOT NULL AND close_minute IS NOT NULL
            AND open_minute >= 0 AND close_minute <= 1440 AND open_minute < close_minute)
    )
);
