-- V150, not V149: feat/xbox-presence-variants (#209) takes V149.
-- The variants an admin observes on a member in debug mode, beside the variant that drives the member's live.
CREATE TABLE experiment_observation (
    id               UUID        PRIMARY KEY,
    user_id          UUID        NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    experiment_key   VARCHAR(100) NOT NULL,
    variant_key      VARCHAR(100) NOT NULL,
    started_at       TIMESTAMPTZ NOT NULL,
    stopped_at       TIMESTAMPTZ,
    suspended_reason VARCHAR(200)
);

CREATE UNIQUE INDEX ux_experiment_observation_active
    ON experiment_observation (user_id, experiment_key, variant_key) WHERE stopped_at IS NULL;

-- What each variant (observed or effective) saw, as its experiment's adapter wrote it.
CREATE TABLE experiment_observation_sample (
    id             UUID        PRIMARY KEY,
    user_id        UUID        NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    experiment_key VARCHAR(100) NOT NULL,
    variant_key    VARCHAR(100) NOT NULL,
    at             TIMESTAMPTZ NOT NULL,
    payload        TEXT        NOT NULL
);

CREATE INDEX ix_experiment_observation_sample_member
    ON experiment_observation_sample (user_id, experiment_key, at);
