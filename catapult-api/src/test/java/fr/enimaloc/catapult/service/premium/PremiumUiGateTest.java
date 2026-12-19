package fr.enimaloc.catapult.service.premium;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PremiumUiGateTest {

    private final ExperimentService experiments = mock(ExperimentService.class);
    private final PremiumUiGate gate = new PremiumUiGate(experiments);
    private final UserAccount user = new UserAccount();

    @Test
    void isRolledOutForReadsWithoutAssigning() {
        when(experiments.isRolledOut(user, PremiumUiGate.EXPERIMENT_KEY)).thenReturn(true);

        assertThat(gate.isRolledOutFor(user)).isTrue();
        verify(experiments).isRolledOut(user, PremiumUiGate.EXPERIMENT_KEY);
        verifyNoMoreInteractions(experiments);
    }
}
