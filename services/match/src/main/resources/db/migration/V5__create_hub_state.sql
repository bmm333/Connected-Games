CREATE TABLE hub_state (
    venue_id    uuid    PRIMARY KEY,
    online  boolean NOT NULL,
    since   timestamptz NOT NULL,
    last_status_at  timestamptz,
    version text    CHECK (length(version) BETWEEN 1 AND 64),
    tables  uuid[]  CHECK (cardinality(tables) <= 64),
    pending_events  bigint  CHECK (pending_events >= 0),
    local_broker    boolean,
    CONSTRAINT hub_state_status_check CHECK (
        (last_status_at IS NULL AND version IS NULL AND tables IS NULL AND pending_events IS NULL AND local_broker IS NULL)
        OR (last_status_at IS NOT NULL AND version IS NOT NULL AND tables IS NOT NULL AND pending_events IS NOT NULL
            AND local_broker IS NOT NULL))
);
