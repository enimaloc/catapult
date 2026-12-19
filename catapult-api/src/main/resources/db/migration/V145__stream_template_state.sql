-- What a channel's live stream looks like right now, for the event messages (Twitchat payloads, Discord
-- webhooks): game, category, title and the flags of the binding applied. One row per live channel, removed when
-- the stream goes offline; event messages read it instead of asking Twitch for every event.
CREATE TABLE stream_template_state (
    user_id       UUID         PRIMARY KEY REFERENCES user_account (id) ON DELETE CASCADE,
    game_name     VARCHAR(255),
    category_id   VARCHAR(64),
    category      VARCHAR(255),
    title         VARCHAR(255),
    mature        BOOLEAN      NOT NULL DEFAULT FALSE,
    is_custom     BOOLEAN      NOT NULL DEFAULT FALSE,
    is_incomplete BOOLEAN      NOT NULL DEFAULT FALSE,
    has_tw        BOOLEAN      NOT NULL DEFAULT FALSE,
    is_no_game    BOOLEAN      NOT NULL DEFAULT FALSE,
    updated_at    TIMESTAMPTZ  NOT NULL
);
