CREATE TABLE seat_request (
    id  uuid    PRIMARY KEY,
    venue_id    uuid    NOT NULL,
    table_id    uuid    NOT NULL,
    player_id   text    NOT NULL CHECK (player_id <> '' AND length(player_id) <= 64),
    kind    text    NOT NULL CHECK (kind IN ('JOIN','LEAVE')),
    side    text    CHECK (side IN ('RED','BLUE')),
    status  text    NOT NULL CHECK (status IN ('PENDING','ACCEPTED','REFUSED')),
    reason  text    CHECK (reason IN ('BAD_CODE','SIDE_TAKEN','ALREADY_SEATED','NOT_SEATED','UNKNOWN_TABLE','NO_ANSWER')),
    created_at  timestamptz NOT NULL,
    CONSTRAINT seat_request_side_of_join_check CHECK ((kind = 'JOIN') = (side IS NOT NULL)),
    CONSTRAINT seat_request_reason_of_refusal_check CHECK ((status = 'REFUSED') = (reason IS NOT NULL))
);
