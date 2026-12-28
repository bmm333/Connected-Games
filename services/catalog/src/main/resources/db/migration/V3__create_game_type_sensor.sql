CREATE TABLE game_type_sensor (
    id  uuid    PRIMARY KEY,
    game_type_id    uuid    NOT NULL REFERENCES game_type (id) ON DELETE CASCADE,
    ordinal integer NOT NULL CHECK (ordinal >= 0),
    name    text    NOT NULL,
    kind    text    NOT NULL CHECK (kind IN ('CAMERA','IR','EMULATED')),
    signal  text    NOT NULL CHECK (signal IN ('SCORE','START','END')),
    side    text    CHECK (side IN ('RED','BLUE')),
    CHECK ((signal = 'SCORE') = (side IS NOT NULL)),
    UNIQUE (game_type_id, name),
    UNIQUE (game_type_id, ordinal)
);
