-- The sources a game's events are read from (achievements, stats), set by an admin on the game's mapping:
-- false keeps Catapult's choice after where the game was detected; true: game_mapping_event_provider, even none.
ALTER TABLE game_mapping ADD COLUMN event_providers_overridden BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE game_mapping_event_provider (
    mapping_id UUID        NOT NULL REFERENCES game_mapping (id) ON DELETE CASCADE,
    provider   VARCHAR(32) NOT NULL,
    PRIMARY KEY (mapping_id, provider)
);
