package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Whether a member's Xbox presence goes through the realtime socket: Xbox turned on AND experiment
 * {@value #EXPERIMENT_KEY} rolled out for them.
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
     * Whether the member is in the experiment's enabled variant, assigning them by its rules when they are not yet:
     * no page asks for this experiment, so the reconcile is where members get enrolled.
     */
    public boolean evaluate(UserAccount user) {
        return xboxEnabled && experimentService.evaluateGate(user, EXPERIMENT_KEY);
    }
}
