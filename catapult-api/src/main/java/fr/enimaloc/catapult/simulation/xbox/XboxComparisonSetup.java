package fr.enimaloc.catapult.simulation.xbox;

import fr.enimaloc.catapult.common.dto.experiment.MoveAssignmentRequest;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.domain.debug.MemberDebugSession;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentVariant;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GetterConfigRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentRepository;
import fr.enimaloc.catapult.service.debug.MemberDebugService;
import fr.enimaloc.catapult.service.experiment.ExperimentAdminService;
import fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant;
import fr.enimaloc.catapult.service.xbox.rta.XboxRealtimeGate;
import fr.enimaloc.catapult.simulation.CallSetting;
import fr.enimaloc.catapult.simulation.SimulatedCalls;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.simulation.account.FictitiousIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sets up the Xbox presence comparison: one fictitious account per variant other than control, each borrowing the
 * source account's Xbox link, with a real presence call, its getter on, pinned to its variant and in debug mode.
 * Running it again changes nothing but what drifted. One transaction: the experiment's variants are read lazily,
 * and a failure leaves no half-pinned account.
 */
@Slf4j
@Service
@Profile("mock")
@ConditionalOnBooleanProperty("catapult.simulation.enabled")
@DependsOn("mockGuard")
public class XboxComparisonSetup {

    /** The variants compared, in the order the panel shows them; {@code enabled} is the reference. */
    public static final List<XboxPresenceVariant> VARIANTS = List.of(XboxPresenceVariant.DEVICES,
        XboxPresenceVariant.RICHPRESENCE, XboxPresenceVariant.FRIEND, XboxPresenceVariant.PEOPLEHUB);

    private final FictitiousAccountService accounts;
    private final UserAccountRepository users;
    private final GetterConfigRepository getters;
    private final SimulationRegistry registry;
    private final ExperimentRepository experiments;
    private final ExperimentAdminService experimentAdmin;
    private final MemberDebugService debug;

    public XboxComparisonSetup(FictitiousAccountService accounts, UserAccountRepository users,
                               GetterConfigRepository getters, SimulationRegistry registry,
                               ExperimentRepository experiments, ExperimentAdminService experimentAdmin,
                               MemberDebugService debug) {
        this.accounts = accounts;
        this.users = users;
        this.getters = getters;
        this.registry = registry;
        this.experiments = experiments;
        this.experimentAdmin = experimentAdmin;
        this.debug = debug;
    }

    /** The username of the comparison account for {@code variant}. */
    public static String usernameOf(XboxPresenceVariant variant) {
        return "xbox-" + variant.key();
    }

    /**
     * @return the comparison accounts' ids by variant key
     * @throws IllegalArgumentException when {@code sourceId} is no account
     * @throws IllegalStateException    when the experiment is missing or ended
     */
    @Transactional
    public Map<String, UUID> setUp(UUID sourceId) {
        if (sourceId == null || users.findById(sourceId).isEmpty()) {
            throw new IllegalArgumentException("Unknown source account " + sourceId);
        }
        Experiment experiment = experiments.findByKey(XboxRealtimeGate.EXPERIMENT_KEY)
            .orElseThrow(() -> new IllegalStateException("The Xbox presence experiment is missing"));
        if (experiment.getStatus() == Experiment.Status.ENDED) {
            throw new IllegalStateException("The Xbox presence experiment has ended");
        }
        if (experiment.getStatus() != Experiment.Status.ACTIVE) {
            experimentAdmin.activate(experiment.getId());
        }

        Map<String, UUID> ids = new LinkedHashMap<>();
        for (XboxPresenceVariant variant : VARIANTS) {
            UserAccount account = accountFor(variant);
            enableXboxGetter(account);
            registry.setBorrowedXbox(account.getId(), sourceId);
            registry.set(account.getId(), SimulatedCalls.XBOX_PRESENCE, CallSetting.real());
            experimentAdmin.moveAssignment(experiment.getId(), account.getId(),
                new MoveAssignmentRequest(variantOf(experiment, variant).getId()));
            if (debug.state(account.getId()).filter(MemberDebugSession::isActive).isEmpty()) {
                debug.enable(account.getId(), false, 0, null);
            }
            ids.put(variant.key(), account.getId());
        }
        log.info("Xbox comparison set up on {} accounts", ids.size());
        return ids;
    }

    private UserAccount accountFor(XboxPresenceVariant variant) {
        String username = usernameOf(variant);
        return accounts.list().stream()
            .filter(account -> username.equals(account.getTwitchUsername()))
            .findFirst()
            .orElseGet(() -> accounts.create(FictitiousIdentity.named(username), false, List.of(), true));
    }

    private void enableXboxGetter(UserAccount account) {
        GetterConfig xbox = getters.findByUserAndProvider(account, GetterConfig.Provider.XBOX).orElseGet(() -> {
            GetterConfig created = new GetterConfig();
            created.setUser(account);
            created.setProvider(GetterConfig.Provider.XBOX);
            created.setPriority(getters.findByUserOrderByPriorityAsc(account).size() + 1);
            return created;
        });
        if (!xbox.isEnabled() || xbox.getId() == null) {
            xbox.setEnabled(true);
            getters.save(xbox);
        }
    }

    private static ExperimentVariant variantOf(Experiment experiment, XboxPresenceVariant variant) {
        return experiment.getVariants().stream()
            .filter(v -> variant.key().equals(v.getKey()))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Variant " + variant.key() + " is missing"));
    }
}
