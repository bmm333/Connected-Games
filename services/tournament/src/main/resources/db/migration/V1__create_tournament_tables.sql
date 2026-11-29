CREATE TABLE tournament (
    id uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    venue_id uuid,
    game_type_id uuid NOT NULL,
    squad_size integer NOT NULL CHECK (squad_size >= 1),
    name text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 120),
    description text CHECK (char_length(description) <= 2000),
    status text NOT NULL CHECK (status IN ('DRAFT','REGISTRATION_OPEN','IN_PROGRESS','COMPLETED','CANCELLED')),
    format text NOT NULL CHECK (format IN ('SINGLE_ELIMINATION')),
    seeding text NOT NULL CHECK (seeding IN ('MANUAL','RANDOM')),
    third_place_match boolean NOT NULL,
    points_win numeric NOT NULL CHECK (points_win >= 0),
    points_draw numeric NOT NULL CHECK (points_draw >= 0),
    points_loss numeric NOT NULL CHECK (points_loss >= 0),
    min_participants integer NOT NULL CHECK (min_participants >= 2),
    max_participants integer CHECK (max_participants >= min_participants AND max_participants <= 128),
    starts_at timestamptz,
    registration_closes_at timestamptz,
    created_at timestamptz NOT NULL,
    started_at timestamptz,
    completed_at timestamptz
);

CREATE INDEX tournament_created_idx ON tournament (created_at DESC, id);
CREATE INDEX tournament_organization_idx ON tournament (organization_id);

CREATE TABLE tournament_tiebreaker (
    tournament_id uuid NOT NULL REFERENCES tournament (id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    tiebreaker text NOT NULL CHECK (tiebreaker IN ('WINS','SCORE_DIFFERENCE','SCORE_FOR','HEAD_TO_HEAD','BUCHHOLZ')),
    PRIMARY KEY (tournament_id, position)
);

CREATE TABLE registration (
    id uuid PRIMARY KEY,
    tournament_id uuid NOT NULL REFERENCES tournament (id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    participant_id text NOT NULL CHECK (participant_id <> ''),
    display_name text NOT NULL CHECK (char_length(display_name) BETWEEN 1 AND 60),
    seed integer CHECK (seed >= 1),
    registered_at timestamptz NOT NULL,
    UNIQUE (tournament_id, participant_id),
    UNIQUE (id, tournament_id)
);

CREATE INDEX registration_tournament_idx ON registration (tournament_id, position);

CREATE TABLE registration_member (
    registration_id uuid NOT NULL,
    tournament_id uuid NOT NULL,
    position integer NOT NULL CHECK (position >= 0),
    player_id uuid NOT NULL,
    display_name text NOT NULL CHECK (char_length(display_name) BETWEEN 1 AND 60),
    PRIMARY KEY (registration_id, position),
    UNIQUE (tournament_id, player_id),
    FOREIGN KEY (registration_id, tournament_id) REFERENCES registration (id, tournament_id) ON DELETE CASCADE
);

CREATE INDEX registration_member_player_idx ON registration_member (player_id);

CREATE TABLE tournament_match (
    id uuid PRIMARY KEY,
    tournament_id uuid NOT NULL REFERENCES tournament (id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    round integer NOT NULL CHECK (round >= 1),
    slot integer NOT NULL CHECK (slot >= 0),
    third_place boolean NOT NULL,
    red_participant_id text,
    red_display_name text,
    blue_participant_id text,
    blue_display_name text,
    winner_goes_to_match_id uuid,
    winner_goes_to_side text CHECK (winner_goes_to_side IN ('RED','BLUE')),
    loser_goes_to_match_id uuid,
    loser_goes_to_side text CHECK (loser_goes_to_side IN ('RED','BLUE')),
    winner_side text CHECK (winner_side IN ('RED','BLUE')),
    red_score integer CHECK (red_score >= 0),
    blue_score integer CHECK (blue_score >= 0),
    result_source text CHECK (result_source IN ('MATCH','MANUAL','BYE')),
    result_match_id uuid,
    completed_at timestamptz,
    UNIQUE (id, tournament_id),
    CHECK ((red_participant_id IS NULL) = (red_display_name IS NULL)),
    CHECK ((blue_participant_id IS NULL) = (blue_display_name IS NULL)),
    CHECK ((winner_goes_to_match_id IS NULL) = (winner_goes_to_side IS NULL)),
    CHECK ((loser_goes_to_match_id IS NULL) = (loser_goes_to_side IS NULL)),
    CHECK ((result_source IS NULL) = (completed_at IS NULL)),
    CHECK ((result_source IS NULL) = (red_score IS NULL)),
    CHECK ((result_source IS NULL) = (blue_score IS NULL)),
    CHECK (result_source IS NOT NULL OR (winner_side IS NULL AND result_match_id IS NULL)),
    CHECK ((result_source = 'MATCH') = (result_match_id IS NOT NULL)),
    FOREIGN KEY (winner_goes_to_match_id, tournament_id) REFERENCES tournament_match (id, tournament_id)
        DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY (loser_goes_to_match_id, tournament_id) REFERENCES tournament_match (id, tournament_id)
        DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX tournament_match_tournament_idx ON tournament_match (tournament_id, position);
