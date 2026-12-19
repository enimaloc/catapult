-- Game State Integration (CS2, Dota 2): the game posts its state to Catapult with a per-member token. The token
-- is kept encrypted (so the member can see it again) and as its SHA-256 (so a request is matched without
-- decrypting anything).
CREATE TABLE gsi_token (
    user_id         UUID         PRIMARY KEY REFERENCES user_account (id) ON DELETE CASCADE,
    token_encrypted TEXT         NOT NULL,
    token_hash      CHAR(64)     NOT NULL UNIQUE,
    created_at      TIMESTAMPTZ  NOT NULL
);

-- The lines of the live events the two games report, next to the four that exist.
ALTER TABLE game_event_line ALTER COLUMN line TYPE VARCHAR(32);
ALTER TABLE game_event_line DROP CONSTRAINT game_event_line_line;
ALTER TABLE game_event_line ADD CONSTRAINT game_event_line_line CHECK (line IN (
    'MATCH_ENDED', 'ACHIEVEMENTS', 'NOTABLE_STATS', 'RULE',
    'KILL_SCORED', 'PLAYER_DIED', 'ASSIST_MADE', 'MULTIKILL_SCORED', 'KILLSTREAK_REACHED', 'ROUND_WON',
    'ROUND_LOST', 'MVP_EARNED', 'BOMB_PLANTED', 'BOMB_DEFUSED', 'BOMB_EXPLODED', 'CLUTCH_WON', 'OPENING_KILL',
    'TEAMMATE_ACE', 'MATCH_STARTED', 'HERO_LEVEL_UP', 'ITEM_PURCHASED', 'ROSHAN_KILLED', 'AEGIS_PICKED_UP',
    'TIP_RECEIVED', 'BUILDING_LOST', 'BUYBACK_USED'));
