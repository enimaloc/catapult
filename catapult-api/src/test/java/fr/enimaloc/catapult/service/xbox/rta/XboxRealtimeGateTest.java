package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.ExperimentAssignmentRule;
import fr.enimaloc.catapult.experiment.ExperimentSpec;
import fr.enimaloc.catapult.experiment.XboxRealtimePresenceExperiment;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class XboxRealtimeGateTest {

    private final ExperimentService experiments = mock(ExperimentService.class);
    private final UserAccount user = new UserAccount();

    @Test
    void experimentDeclaresTheGateKey_everyoneEnabledOnceActive() {
        ExperimentSpec spec = XboxRealtimePresenceExperiment.class.getAnnotation(ExperimentSpec.class);

        assertThat(spec.key()).isEqualTo(XboxRealtimeGate.EXPERIMENT_KEY).isEqualTo("xbox.realtime-presence");
        assertThat(spec.variants()).extracting(ExperimentSpec.Variant::key).containsExactly("control", "enabled");
        assertThat(spec.variants()).extracting(ExperimentSpec.Variant::weight).containsExactly(0, 100);
        assertThat(spec.variants()[0].control()).isTrue();
        assertThat(spec.rules()).singleElement().satisfies(rule -> {
            assertThat(rule.type()).isEqualTo(ExperimentAssignmentRule.RuleType.RANDOM);
            assertThat(rule.percent()).isEqualTo(100);
        });
    }

    @Test
    void evaluateAssignsThroughTheExperiment() {
        when(experiments.evaluateGate(user, "xbox.realtime-presence")).thenReturn(true);

        assertThat(new XboxRealtimeGate(experiments, true).evaluate(user)).isTrue();
        verify(experiments).evaluateGate(user, "xbox.realtime-presence");
    }

    @Test
    void evaluateIsFalseWithoutXbox() {
        assertThat(new XboxRealtimeGate(experiments, false).evaluate(user)).isFalse();
        verifyNoInteractions(experiments);
    }
}
