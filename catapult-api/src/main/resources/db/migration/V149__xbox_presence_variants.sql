-- ============================================================
-- V149 — the Xbox presence experiment gains its other sources
-- ============================================================
-- ExperimentSynchronizer only creates an experiment that has no row yet, so the variants added to
-- XboxRealtimePresenceExperiment reach an existing database through this migration. At weight 0 they get no member:
-- members already in "enabled" stay there. On a fresh database this is a no-op.

UPDATE experiments SET name = 'Xbox presence' WHERE key = 'xbox.realtime-presence';

INSERT INTO experiment_variants (experiment_id, internal_id, key, name, weight, is_control)
SELECT e.id, v.internal_id, v.key, v.name, 0, false
FROM experiments e
CROSS JOIN (VALUES (2, 'richpresence', 'Richpresence on the member''s socket'),
                   (3, 'friend', 'Richpresence from the Catapult friend account'),
                   (4, 'peoplehub', 'Presence read through peoplehub')) AS v(internal_id, key, name)
WHERE e.key = 'xbox.realtime-presence'
  AND NOT EXISTS (
      SELECT 1 FROM experiment_variants ev
      WHERE ev.experiment_id = e.id AND ev.key = v.key
  );
