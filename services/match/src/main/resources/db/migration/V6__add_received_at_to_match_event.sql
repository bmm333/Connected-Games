ALTER TABLE match_event ADD COLUMN received_at timestamptz;

UPDATE match_event SET received_at = occurred_at;

ALTER TABLE match_event ALTER COLUMN received_at SET NOT NULL;

ALTER TABLE match_event ALTER COLUMN received_at SET DEFAULT now();

CREATE INDEX match_event_venue_table_received_idx ON match_event (venue_id, table_id, received_at);
