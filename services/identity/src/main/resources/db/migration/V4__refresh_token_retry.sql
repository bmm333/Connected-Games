ALTER TABLE refresh_token ADD COLUMN replaced_by text;
ALTER TABLE refresh_token ADD COLUMN retried_at timestamptz;
