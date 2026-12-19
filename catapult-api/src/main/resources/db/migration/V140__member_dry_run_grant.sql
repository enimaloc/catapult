-- V140, not V139: feat/webhooks (#186) takes V139.
-- A member who switched off the dry run an admin had put them in may switch it on again themself: this row is that
-- right, kept from their switch-off until they use it, or until an admin switches the dry run on or off (which
-- takes it away).
CREATE TABLE member_dry_run_grant (
    user_id    UUID        PRIMARY KEY REFERENCES user_account (id) ON DELETE CASCADE,
    granted_by UUID,
    granted_at TIMESTAMPTZ NOT NULL
);
