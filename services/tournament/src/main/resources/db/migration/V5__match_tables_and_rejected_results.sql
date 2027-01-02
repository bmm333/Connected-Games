ALTER TABLE tournament_match
    ADD COLUMN table_venue_id uuid,
    ADD COLUMN table_id uuid,
    ADD COLUMN played_venue_id uuid,
    ADD COLUMN played_table_id uuid,
    ADD CONSTRAINT tournament_match_table_check CHECK ((table_venue_id IS NULL) = (table_id IS NULL)),
    ADD CONSTRAINT tournament_match_played_check CHECK ((played_venue_id IS NULL) = (played_table_id IS NULL)),
    ADD CONSTRAINT tournament_match_played_result_check
        CHECK (played_venue_id IS NULL OR (result_source IS NOT NULL AND result_source IN ('MATCH','MANUAL')));

CREATE INDEX tournament_match_table_venue_idx ON tournament_match (table_venue_id) WHERE table_venue_id IS NOT NULL;

CREATE TABLE rejected_result (
    match_id uuid PRIMARY KEY,
    tournament_id uuid NOT NULL REFERENCES tournament (id) ON DELETE CASCADE,
    tournament_match_id uuid NOT NULL,
    reason text NOT NULL CHECK (reason IN ('NOT_ON_A_TABLE','OTHER_TABLE','OTHER_GAME','OTHER_PARTICIPANTS',
                                           'ALREADY_PLAYED','OTHER_TENANT')),
    venue_id uuid,
    table_id uuid,
    game_type_id uuid,
    winner_side text CHECK (winner_side IN ('RED','BLUE')),
    red_participant_id text,
    blue_participant_id text,
    red_score integer NOT NULL CHECK (red_score >= 0),
    blue_score integer NOT NULL CHECK (blue_score >= 0),
    ended_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL
);

CREATE INDEX rejected_result_tournament_idx ON rejected_result (tournament_id, received_at DESC, match_id);
