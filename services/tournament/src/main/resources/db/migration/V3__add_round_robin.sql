ALTER TABLE tournament DROP CONSTRAINT tournament_format_check;
ALTER TABLE tournament ADD CONSTRAINT tournament_format_check CHECK (format IN ('SINGLE_ELIMINATION','ROUND_ROBIN'));
ALTER TABLE tournament ADD COLUMN legs integer CHECK (legs BETWEEN 1 AND 2);
ALTER TABLE tournament ADD CONSTRAINT tournament_legs_format_check CHECK ((format = 'ROUND_ROBIN') = (legs IS NOT NULL));
