ALTER TABLE device ADD COLUMN last_seen_at timestamptz;
UPDATE device SET last_seen_at = paired_at;
ALTER TABLE device ALTER COLUMN last_seen_at SET NOT NULL;
ALTER TABLE device ALTER COLUMN last_seen_at SET DEFAULT now();
ALTER TABLE device ADD CHECK (last_seen_at >= paired_at);

CREATE INDEX device_venue_last_seen_idx ON device (venue_id, last_seen_at DESC);
