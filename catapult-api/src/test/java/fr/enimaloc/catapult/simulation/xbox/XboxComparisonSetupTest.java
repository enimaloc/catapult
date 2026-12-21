package fr.enimaloc.catapult.simulation.xbox;

import fr.enimaloc.catapult.common.dto.experiment.MoveAssignmentRequest;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentVariant;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GetterConfigRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentRepository;
import fr.enimaloc.catapult.service.debug.MemberDebugService;
import fr.enimaloc.catapult.domain.debug.MemberDebugSession;
import fr.enimaloc.catapult.service.experiment.ExperimentAdminService;
import fr.enimaloc.catapult.service.xbox.rta.XboxRealtimeGate;
import fr.enimaloc.catapult.simulation.CallSetting;
import fr.enimaloc.catapult.simulation.SimulatedCalls;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.simulation.account.FictitiousIdentity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class XboxComparisonSetupTest {

    private final FictitiousAccountService accounts = mock(FictitiousAccountService.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final GetterConfigRepository getters = mock(GetterConfigRepository.class);
    private final SimulationRegistry registry = mock(SimulationRegistry.class);
    private final ExperimentRepository experiments = mock(ExperimentRepository.class);
    private final ExperimentAdminService experimentAdmin = mock(ExperimentAdminService.class);
    private final MemberDebugService debug = mock(MemberDebugService.class);
    private final XboxComparisonSetup setup = new XboxComparisonSetup(accounts, users, getters, registry, experiments,
        experimentAdmin, debug);

    private final List<UserAccount> created = new ArrayList<>();
    private final Experiment experiment = new Experiment();
    private final UserAccount source = account("xbox-source");

    private static UserAccount account(String username) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setTwitchId("m" + Math.abs(username.hashCode()));
        account.setTwitchUsername(username);
        return account;
    }

    @BeforeEach
    void setUp() {
        experiment.setId(UUID.randomUUID());
        experiment.setKey(XboxRealtimeGate.EXPERIMENT_KEY);
        experiment.setStatus(Experiment.Status.DRAFT);
        for (String key : List.of("control", "enabled", "richpresence", "friend", "peoplehub")) {
            ExperimentVariant variant = new ExperimentVariant();
            variant.setId(UUID.randomUUID());
            variant.setKey(key);
            experiment.getVariants().add(variant);
        }
        when(experiments.findByKey(XboxRealtimeGate.EXPERIMENT_KEY)).thenReturn(Optional.of(experiment));
        when(users.findById(source.getId())).thenReturn(Optional.of(source));
        when(accounts.list()).thenAnswer(i -> List.copyOf(created));
        when(accounts.create(any(FictitiousIdentity.class), anyBoolean(), anyList(), anyBoolean())).thenAnswer(i -> {
            UserAccount account = account(((FictitiousIdentity) i.getArgument(0)).username());
            created.add(account);
            return account;
        });
        when(getters.findByUserAndProvider(any(), eq(GetterConfig.Provider.XBOX))).thenReturn(Optional.empty());
        when(debug.state(any())).thenReturn(Optional.empty());
    }

    private UUID variantId(String key) {
        return experiment.getVariants().stream().filter(v -> v.getKey().equals(key)).findFirst().orElseThrow().getId();
    }

    @Test
    void setupIsIdempotent_andPinsEachVariant() {
        Map<String, UUID> first = setup.setUp(source.getId());
        experiment.setStatus(Experiment.Status.ACTIVE);
        Map<String, UUID> second = setup.setUp(source.getId());

        assertThat(first).containsOnlyKeys("enabled", "richpresence", "friend", "peoplehub").isEqualTo(second);
        verify(accounts, times(4)).create(any(FictitiousIdentity.class), eq(false), anyList(), eq(true));
        verify(experimentAdmin, times(1)).activate(experiment.getId());
        first.forEach((variant, id) -> {
            verify(registry, times(2)).setBorrowedXbox(id, source.getId());
            verify(registry, times(2)).set(id, SimulatedCalls.XBOX_PRESENCE, CallSetting.real());
            verify(experimentAdmin, times(2)).moveAssignment(experiment.getId(), id,
                new MoveAssignmentRequest(variantId(variant)));
            verify(debug, times(2)).enable(id, false, 0, null);
        });
        assertThat(created).extracting(UserAccount::getTwitchUsername)
            .containsExactlyInAnyOrder("xbox-enabled", "xbox-richpresence", "xbox-friend", "xbox-peoplehub");
    }

    @Test
    void debugAlreadyOnIsLeftAlone() {
        MemberDebugSession on = new MemberDebugSession();
        on.setActive(true);
        when(debug.state(any())).thenReturn(Optional.of(on));

        setup.setUp(source.getId());

        verify(debug, never()).enable(any(), anyBoolean(), org.mockito.ArgumentMatchers.anyDouble(), any());
    }

    @Test
    void setupWithoutSourceIsRefused() {
        UUID unknown = UUID.randomUUID();
        when(users.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> setup.setUp(unknown)).isInstanceOf(IllegalArgumentException.class);
        verify(accounts, never()).create(any(), anyBoolean(), anyList(), anyBoolean());
    }
}
