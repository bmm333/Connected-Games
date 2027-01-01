CREATE TABLE tournament_venue (
    tournament_id uuid NOT NULL REFERENCES tournament (id) ON DELETE CASCADE,
    venue_id uuid NOT NULL,
    PRIMARY KEY (tournament_id, venue_id)
);

CREATE INDEX tournament_venue_venue_idx ON tournament_venue (venue_id);

INSERT INTO tournament_venue (tournament_id, venue_id)
SELECT id, venue_id FROM tournament WHERE venue_id IS NOT NULL;
