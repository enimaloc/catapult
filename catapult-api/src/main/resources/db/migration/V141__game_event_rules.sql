-- The event rules of a game card (game-events experiment): follow a stat of the game (every change of it is sent)
-- or a threshold on it (sent when crossed in `direction`, UP or DOWN). `provider` is the public name of where the
-- stat is read (steam, faceit...), `stat_key` its key there. Deleting the card (or the member) deletes its rules.
CREATE TABLE game_event_rule (
    id          UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    binding_id  UUID           NOT NULL REFERENCES game_binding (id) ON DELETE CASCADE,
    provider    VARCHAR(32)    NOT NULL,
    stat_key    VARCHAR(128)   NOT NULL,
    threshold   NUMERIC(20, 4),
    direction   VARCHAR(8),
    created_at  TIMESTAMPTZ    NOT NULL,
    CONSTRAINT game_event_rule_threshold_direction CHECK ((threshold IS NULL) = (direction IS NULL)),
    CONSTRAINT game_event_rule_direction CHECK (direction IS NULL OR direction IN ('UP', 'DOWN'))
);
CREATE UNIQUE INDEX game_event_rule_unique_idx
    ON game_event_rule (binding_id, provider, stat_key, COALESCE(threshold, -1), COALESCE(direction, ''));
