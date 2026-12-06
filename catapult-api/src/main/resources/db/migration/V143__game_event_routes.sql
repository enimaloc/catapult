-- Where the game events of a member go (game-events experiment). A line is one kind of event (match ended,
-- achievements, notable stats, or one rule) in one scope: a game card (BINDING), every game (ALL_GAMES) or the
-- games whose card is incomplete (INCOMPLETE). A line that exists is customized: its routes (Twitchat or one of
-- the member's webhooks) are exactly where its events go, none included; a line that does not exist follows the
-- default of its scope. Deleting the member, the card or the rule deletes the lines, a line its routes. A routed
-- webhook cannot be deleted alone: the check is deferred, so that deleting the account (which deletes both) works.
CREATE TABLE game_event_line (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    binding_id  UUID         REFERENCES game_binding (id) ON DELETE CASCADE,
    scope       VARCHAR(16)  NOT NULL,
    line        VARCHAR(16)  NOT NULL,
    rule_id     UUID         REFERENCES game_event_rule (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT game_event_line_scope CHECK (scope IN ('BINDING', 'ALL_GAMES', 'INCOMPLETE')),
    CONSTRAINT game_event_line_line CHECK (line IN ('MATCH_ENDED', 'ACHIEVEMENTS', 'NOTABLE_STATS', 'RULE')),
    CONSTRAINT game_event_line_binding CHECK ((binding_id IS NOT NULL) = (scope = 'BINDING')),
    CONSTRAINT game_event_line_rule CHECK ((rule_id IS NOT NULL) = (line = 'RULE')),
    CONSTRAINT game_event_line_unique UNIQUE NULLS NOT DISTINCT (user_id, scope, binding_id, line, rule_id)
);
CREATE INDEX game_event_line_binding_idx ON game_event_line (binding_id);
CREATE INDEX game_event_line_rule_idx ON game_event_line (rule_id);

CREATE TABLE game_event_route (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    line_id      UUID         NOT NULL REFERENCES game_event_line (id) ON DELETE CASCADE,
    destination  VARCHAR(16)  NOT NULL,
    webhook_id   UUID         REFERENCES webhook (id) DEFERRABLE INITIALLY DEFERRED,
    created_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT game_event_route_destination CHECK (destination IN ('TWITCHAT', 'WEBHOOK')),
    CONSTRAINT game_event_route_webhook CHECK ((webhook_id IS NOT NULL) = (destination = 'WEBHOOK')),
    CONSTRAINT game_event_route_unique UNIQUE NULLS NOT DISTINCT (line_id, destination, webhook_id)
);
CREATE INDEX game_event_route_webhook_idx ON game_event_route (webhook_id);

-- The rules that already exist get their line.
INSERT INTO game_event_line (user_id, binding_id, scope, line, rule_id, created_at)
SELECT b.user_id, r.binding_id, 'BINDING', 'RULE', r.id, now()
FROM game_event_rule r JOIN game_binding b ON b.id = r.binding_id;
