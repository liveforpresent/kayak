CREATE TABLE place_history (
    id          uuid PRIMARY KEY,
    place_id    text NOT NULL CONSTRAINT fk_place_history_place REFERENCES place,
    actor_id    uuid NOT NULL CONSTRAINT fk_place_history_actor REFERENCES member,
    before      jsonb NOT NULL,
    after       jsonb NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX ix_place_history_place_id ON place_history (place_id);
