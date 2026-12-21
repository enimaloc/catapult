package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * How a member's Xbox presence is read: the variant of experiment {@value #EXPERIMENT_KEY} they are in, Xbox turned
 * on; {@link XboxPresenceVariant#CONTROL} otherwise.
 */
@Service
public class XboxRealtimeGate {

    public static final String EXPERIMENT_KEY = "xbox.realtime-presence";

    private final ExperimentService experimentService;
    private final boolean xboxEnabled;

    public XboxRealtimeGate(ExperimentService experimentService,
                            @Value("${xbox.enabled:false}") boolean xboxEnabled) {
        this.experimentService = experimentService;
        this.xboxEnabled = xboxEnabled;
    }

    /**
     * The member's variant, assigning them by the experiment's rules when they are not yet in one: no page asks for
     * this experiment, so the reconcile is where members get enrolled.
     */
    public XboxPresenceVariant variantOf(UserAccount user) {
        if (!xboxEnabled) {
            return XboxPresenceVariant.CONTROL;
        }
        return experimentService.getVariantKey(user, EXPERIMENT_KEY)
            .map(XboxPresenceVariant::ofKey)
            .orElse(XboxPresenceVariant.CONTROL);
    }

    /** Whether the member's presence goes through a realtime socket: any variant but {@link XboxPresenceVariant#CONTROL}. */
    public boolean evaluate(UserAccount user) {
        return variantOf(user) != XboxPresenceVariant.CONTROL;
    }
}
