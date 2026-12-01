package fr.enimaloc.catapult.experiment;

import fr.enimaloc.catapult.domain.experiment.ExperimentAssignmentRule.RuleType;

/**
 * Gate of the Xbox realtime presence: an enrolled member keeps a Real-Time Activity socket open, and their presence
 * is only read again over REST after the socket signals a change. Control 0 % / enabled 100 %: once ACTIVE,
 * activating it in the admin works as the feature's switch.
 */
@ExperimentSpec(
        key         = "xbox.realtime-presence",
        name        = "Présence Xbox temps réel",
        description = "Détection Xbox par le WebSocket RTA : la présence n'est relue qu'après un changement signalé",
        variants    = {
                @ExperimentSpec.Variant(key = "control", name = "Appel REST à chaque cycle", weight = 0, control = true),
                @ExperimentSpec.Variant(key = "enabled", name = "Présence temps réel", weight = 100)
        },
        rules = @ExperimentSpec.Rule(type = RuleType.RANDOM, percent = 100)
)
public class XboxRealtimePresenceExperiment {}
