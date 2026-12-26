-- An admin advises making a Steam game private (Steam then stops reporting it as the game being played); each
-- streamer is told once, and says when it is done (told again when Steam still reports it).
ALTER TABLE game_mapping ADD COLUMN steam_private_advised BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE game_binding
    ADD COLUMN steam_private_notified_at     TIMESTAMPTZ,
    ADD COLUMN steam_private_acknowledged_at TIMESTAMPTZ;
