package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/** Whether a member has achievement and stat events: experiment {@value #EXPERIMENT_KEY}. */
@Service
@RequiredArgsConstructor
public class GameEventsGate {

    public static final String EXPERIMENT_KEY = "game-events";

    private final ExperimentService experimentService;

    /** Created DRAFT, so closed to everyone until the admin opens it. */
    @EventListener(ApplicationReadyEvent.class)
    public void ensureExperiment() {
        experimentService.ensureExists(EXPERIMENT_KEY, "enabled");
    }

    /** User-facing paths only: may assign the member to the experiment. */
    public boolean enabled(UserAccount user) {
        return experimentService.evaluateGate(user, EXPERIMENT_KEY);
    }

    /** Background paths (the poller): reads the member's assignment, never creates one. */
    public boolean rolledOut(UserAccount user) {
        return experimentService.isRolledOut(user, EXPERIMENT_KEY);
    }

    public void requireEnabled(UserAccount user) {
        if (!enabled(user)) {
            throw new ApiProblem(ErrorCode.FEATURE_DISABLED, "Feature not enabled");
        }
    }
}
