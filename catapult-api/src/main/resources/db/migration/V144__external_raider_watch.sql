-- Twitch channels outside Catapult that raided a member, watched for 30 days so that their next raids can be recapped.
-- watch_until is pushed forward each time they raid again; the row is deleted once it has passed.
CREATE TABLE watched_raider (
    twitch_id    VARCHAR(64) PRIMARY KEY,
    login        VARCHAR(64) NOT NULL,
    display_name VARCHAR(255),
    watch_until  TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_watched_raider_watch_until ON watched_raider (watch_until);

-- The timeline of a watched channel's live: one row per period spent on a Twitch category.
-- category_id/category_name are null while the category is unknown; ended_at is null for the period still running.
CREATE TABLE external_stream_segment (
    id            UUID PRIMARY KEY,
    twitch_id     VARCHAR(64) NOT NULL REFERENCES watched_raider (twitch_id) ON DELETE CASCADE,
    stream_id     VARCHAR(64) NOT NULL,
    category_id   VARCHAR(64),
    category_name VARCHAR(255),
    started_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    ended_at      TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_external_stream_segment_stream ON external_stream_segment (twitch_id, stream_id);

-- At most one running period per watched channel.
CREATE UNIQUE INDEX idx_external_stream_segment_open ON external_stream_segment (twitch_id) WHERE ended_at IS NULL;
