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
        assertThat(spec.variants()).extracting(ExperimentSpec.Variant::key).containsExactly("control", "enabled",
                "richpresence", "friend", "peoplehub");
        assertThat(spec.variants()).extracting(ExperimentSpec.Variant::weight).containsExactly(0, 100, 0, 0, 0);
        assertThat(spec.variants()[0].control()).isTrue();
        assertThat(spec.rules()).singleElement().satisfies(rule -> {
            assertThat(rule.type()).isEqualTo(ExperimentAssignmentRule.RuleType.RANDOM);
            assertThat(rule.percent()).isEqualTo(100);
        });
    }

    @Test
    void evaluateAssignsThroughTheExperiment() {
        when(experiments.getVariantKey(user, "xbox.realtime-presence")).thenReturn(java.util.Optional.of("enabled"));

        assertThat(new XboxRealtimeGate(experiments, true).evaluate(user)).isTrue();
        verify(experiments).getVariantKey(user, "xbox.realtime-presence");
    }

    @Test
    void variantOf_mapsEachExperimentKey() {
        XboxRealtimeGate gate = new XboxRealtimeGate(experiments, true);
        for (XboxPresenceVariant variant : XboxPresenceVariant.values()) {
            when(experiments.getVariantKey(user, "xbox.realtime-presence")).thenReturn(java.util.Optional.of(variant.key()));
            assertThat(gate.variantOf(user)).isEqualTo(variant);
        }
        when(experiments.getVariantKey(user, "xbox.realtime-presence")).thenReturn(java.util.Optional.of("someday"));
        assertThat(gate.variantOf(user)).isEqualTo(XboxPresenceVariant.DEVICES);
        when(experiments.getVariantKey(user, "xbox.realtime-presence")).thenReturn(java.util.Optional.empty());
        assertThat(gate.variantOf(user)).isEqualTo(XboxPresenceVariant.CONTROL);
        assertThat(XboxPresenceVariant.DEVICES.key()).isEqualTo("enabled");
    }

    @Test
    void variantOfIsControlWithoutXbox() {
        assertThat(new XboxRealtimeGate(experiments, false).variantOf(user)).isEqualTo(XboxPresenceVariant.CONTROL);
        verifyNoInteractions(experiments);
    }

    @Test
    void evaluateIsFalseWithoutXbox() {
        assertThat(new XboxRealtimeGate(experiments, false).evaluate(user)).isFalse();
        verifyNoInteractions(experiments);
    }
}
