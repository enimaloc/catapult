package fr.enimaloc.catapult.experiment;

import fr.enimaloc.catapult.domain.experiment.ExperimentAssignmentRule.RuleType;

/**
 * How a member's Xbox presence is read (see {@code XboxPresenceVariant}): an enrolled member keeps a Real-Time
 * Activity socket open, and their presence is only read again after the socket signals a change. Control 0 % /
 * enabled 100 %; the other sources are at 0 % until compared (V149 adds them to an existing experiment).
 */
@ExperimentSpec(
        key         = "xbox.realtime-presence",
        name        = "Xbox presence",
        description = "Xbox detection through the RTA WebSocket: the presence is only read again after a signalled change",
        variants    = {
                @ExperimentSpec.Variant(key = "control", name = "REST call every cycle", weight = 0, control = true),
                @ExperimentSpec.Variant(key = "enabled", name = "Realtime presence", weight = 100),
                @ExperimentSpec.Variant(key = "richpresence", name = "Richpresence on the member's socket", weight = 0),
                @ExperimentSpec.Variant(key = "friend", name = "Richpresence from the Catapult friend account", weight = 0),
                @ExperimentSpec.Variant(key = "peoplehub", name = "Presence read through peoplehub", weight = 0)
        },
        rules = @ExperimentSpec.Rule(type = RuleType.RANDOM, percent = 100)
)
public class XboxRealtimePresenceExperiment {}
