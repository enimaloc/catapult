package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Whether a member's Xbox presence goes through the realtime socket: Xbox turned on AND experiment
 * {@value #EXPERIMENT_KEY} rolled out for them. Only read from background paths, so it never assigns.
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

    /** Read-only: an unassigned member stays out until a page visit or an admin override assigns them. */
    public boolean isEnabledReadOnly(UserAccount user) {
        return xboxEnabled && experimentService.isRolledOut(user, EXPERIMENT_KEY);
    }
}
