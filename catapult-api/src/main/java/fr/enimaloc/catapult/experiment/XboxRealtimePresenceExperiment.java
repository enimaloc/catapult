package fr.enimaloc.catapult.experiment;

import fr.enimaloc.catapult.domain.experiment.ExperimentAssignmentRule.RuleType;

/**
 * Gate of the Xbox realtime presence: an enrolled member keeps a Real-Time Activity socket open, and their presence
 * is only read again over REST after the socket signals a change. Control 0 % / enabled 100 %: once ACTIVE,
 * activating it in the admin works as the feature's switch.
 */
@ExperimentSpec(
        key         = "xbox.realtime-presence",
        name        = "Xbox realtime presence",
        description = "Xbox detection through the RTA WebSocket: the presence is only read again after a signalled change",
        variants    = {
                @ExperimentSpec.Variant(key = "control", name = "REST call every cycle", weight = 0, control = true),
                @ExperimentSpec.Variant(key = "enabled", name = "Realtime presence", weight = 100)
        },
        rules = @ExperimentSpec.Rule(type = RuleType.RANDOM, percent = 100)
)
public class XboxRealtimePresenceExperiment {}
