package fr.enimaloc.catapult.service.experiment;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentOverride;
import fr.enimaloc.catapult.domain.experiment.ExperimentVariant;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentOverrideRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentVariantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ExperimentAdminServiceForceVariantTest {

    private final ExperimentRepository experiments = mock(ExperimentRepository.class);
    private final ExperimentOverrideRepository overrides = mock(ExperimentOverrideRepository.class);
    private final ExperimentVariantRepository variants = mock(ExperimentVariantRepository.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final ExperimentAdminService admin = new ExperimentAdminService(experiments, null, null, null, users,
            null, overrides, null, variants, null, null, null, null);

    private final Experiment exp = new Experiment();
    private final ExperimentVariant friend = new ExperimentVariant();
    private final UserAccount member = new UserAccount();

    @BeforeEach
    void setUp() {
        exp.setId(UUID.randomUUID());
        exp.setKey("xbox.realtime-presence");
        friend.setId(UUID.randomUUID());
        friend.setKey("friend");
        friend.setExperiment(exp);
        member.setId(UUID.randomUUID());
        when(experiments.findById(exp.getId())).thenReturn(Optional.of(exp));
        when(variants.findById(friend.getId())).thenReturn(Optional.of(friend));
        when(users.findById(member.getId())).thenReturn(Optional.of(member));
    }

    private ExperimentOverride override(ExperimentOverride.OverrideType type, ExperimentOverride.OverrideAction action,
                                        int priority, UserAccount target) {
        ExperimentOverride o = new ExperimentOverride();
        o.setId(UUID.randomUUID());
        o.setExperiment(exp);
        o.setOverrideType(type);
        o.setAction(action);
        o.setPriority(priority);
        o.setTargetUser(target);
        return o;
    }

    @Test
    void forcedVariantForAMember_winsOverAnAttributeOverride() {
        ExperimentOverride attribute = override(ExperimentOverride.OverrideType.ATTRIBUTE,
                ExperimentOverride.OverrideAction.FORCE_EXCLUDE, -2, null);
        when(overrides.findByExperimentOrderByPriorityAsc(exp)).thenReturn(List.of(attribute));

        admin.forceVariantFor(exp.getId(), member.getId(), friend.getId());

        ArgumentCaptor<ExperimentOverride> saved = ArgumentCaptor.forClass(ExperimentOverride.class);
        verify(overrides).save(saved.capture());
        assertThat(saved.getValue().getOverrideType()).isEqualTo(ExperimentOverride.OverrideType.USER);
        assertThat(saved.getValue().getAction()).isEqualTo(ExperimentOverride.OverrideAction.FORCE_VARIANT);
        assertThat(saved.getValue().getTargetUser()).isSameAs(member);
        assertThat(saved.getValue().getTargetVariant()).isSameAs(friend);
        // overrides are read by ascending priority, the first match wins
        assertThat(saved.getValue().getPriority()).isLessThan(-2);
    }

    @Test
    void forcingAgain_replacesTheMembersPreviousForcedVariant() {
        ExperimentOverride previous = override(ExperimentOverride.OverrideType.USER,
                ExperimentOverride.OverrideAction.FORCE_VARIANT, 0, member);
        UserAccount other = new UserAccount();
        other.setId(UUID.randomUUID());
        ExperimentOverride someoneElse = override(ExperimentOverride.OverrideType.USER,
                ExperimentOverride.OverrideAction.FORCE_VARIANT, 0, other);
        when(overrides.findByExperimentOrderByPriorityAsc(exp)).thenReturn(List.of(previous, someoneElse));

        admin.forceVariantFor(exp.getId(), member.getId(), friend.getId());

        verify(overrides).delete(previous);
        verify(overrides, never()).delete(someoneElse);
    }

    @Test
    void aVariantOfAnotherExperiment_isNotFound() {
        Experiment otherExp = new Experiment();
        otherExp.setId(UUID.randomUUID());
        friend.setExperiment(otherExp);

        assertThatThrownBy(() -> admin.forceVariantFor(exp.getId(), member.getId(), friend.getId()))
                .isInstanceOf(ResponseStatusException.class);
        verify(overrides, never()).save(any());
    }
}
