package fr.enimaloc.catapult.service.dryrun;

import fr.enimaloc.catapult.domain.dryrun.MemberDryRun;
import fr.enimaloc.catapult.domain.dryrun.MemberDryRunGrant;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.dryrun.MemberDryRunGrantRepository;
import fr.enimaloc.catapult.repository.dryrun.MemberDryRunRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A member's dry run: an admin switches it on, the admin or the member switches it off. While it is on, Catapult
 * writes nothing public on the member's Twitch channel (see {@link DryRunRegistry#isActive}).
 * <p>
 * A member who switches it off themself keeps the right to switch it back on ({@link MemberDryRunGrant}), until they
 * use it or an admin switches their dry run on or off.
 */
@Slf4j
@Service
public class DryRunService {

    static final String TURNED_ON = "Dry run turned on by an administrator";
    static final String TURNED_OFF = "Dry run turned off";
    static final String TURNED_ON_AGAIN = "Dry run turned on again by the member";

    private final MemberDryRunRepository dryRuns;
    private final MemberDryRunGrantRepository grants;
    private final UserAccountRepository users;
    private final DryRunRegistry registry;
    private final ActivityLogService activityLogService;
    private final Clock clock;

    @Autowired
    public DryRunService(MemberDryRunRepository dryRuns, MemberDryRunGrantRepository grants,
                         UserAccountRepository users, DryRunRegistry registry, ActivityLogService activityLogService) {
        this(dryRuns, grants, users, registry, activityLogService, Clock.systemUTC());
    }

    DryRunService(MemberDryRunRepository dryRuns, MemberDryRunGrantRepository grants, UserAccountRepository users,
                  DryRunRegistry registry, ActivityLogService activityLogService, Clock clock) {
        this.dryRuns = dryRuns;
        this.grants = grants;
        this.users = users;
        this.registry = registry;
        this.activityLogService = activityLogService;
        this.clock = clock;
    }

    /**
     * Puts {@code userId} in dry run on {@code adminId}'s behalf; a right the member had to do it themself is spent.
     * 404 for an unknown member, 409 when already on.
     */
    @Transactional
    public MemberDryRun enable(UUID adminId, UUID userId) {
        requireMember(userId);
        MemberDryRun saved = switchOn(userId, adminId);
        grants.deleteById(userId);
        afterCommit(() -> {
            registry.activate(userId);
            activityLogService.addEntry(userId, "INFO", TURNED_ON);
            log.info("Dry run of {} turned on by {}", userId, adminId);
        });
        return saved;
    }

    /**
     * Puts {@code userId} back in dry run at their own request, which they may only after switching off the one an
     * admin put them in. 404 for an unknown member; 409 without that right, as when already on.
     */
    @Transactional
    public MemberDryRun reenable(UUID userId) {
        requireMember(userId);
        MemberDryRunGrant grant = grants.findById(userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "No dry run to turn back on: only an administrator can put this account in dry run"));
        MemberDryRun saved = switchOn(userId, grant.getGrantedBy());
        grants.delete(grant);
        afterCommit(() -> {
            registry.activate(userId);
            activityLogService.addEntry(userId, "INFO", TURNED_ON_AGAIN);
            log.info("Dry run of {} turned on again by the member", userId);
        });
        return saved;
    }

    /** The new dry run row; {@code enabledBy} is the admin behind it. 409 when already on. */
    private MemberDryRun switchOn(UUID userId, UUID enabledBy) {
        if (dryRuns.findById(userId).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Dry run already active");
        }
        MemberDryRun row = new MemberDryRun();
        row.setUserId(userId);
        row.setEnabledBy(enabledBy);
        row.setEnabledAt(Instant.now(clock));
        return dryRuns.save(row);
    }

    /**
     * Takes {@code userId} out of dry run on an admin's behalf ({@code adminId}, null when unknown), and takes away
     * the member's right to switch it back on, even when it was already off. The member's remembered game is then
     * forgotten, on every instance (see {@link DryRunExitListener}), so the next detection cycle applies what it
     * should. 404 for an unknown member.
     */
    @Transactional
    public void disable(UUID adminId, UUID userId) {
        requireMember(userId);
        grants.deleteById(userId);
        switchOff(adminId, userId);
    }

    /**
     * Takes {@code userId} out of dry run at their own request: they keep the right to switch it back on. 404 for an
     * unknown member; no-op when not in dry run.
     */
    @Transactional
    public void disableByMember(UUID userId) {
        requireMember(userId);
        dryRuns.findById(userId).ifPresent(row -> {
            MemberDryRunGrant grant = new MemberDryRunGrant();
            grant.setUserId(userId);
            grant.setGrantedBy(row.getEnabledBy());
            grant.setGrantedAt(Instant.now(clock));
            grants.save(grant);
        });
        switchOff(userId, userId);
    }

    private void switchOff(UUID byUserId, UUID userId) {
        dryRuns.findById(userId).ifPresent(row -> {
            dryRuns.delete(row);
            afterCommit(() -> {
                try {
                    activityLogService.addEntry(userId, "INFO", TURNED_OFF);
                } catch (RuntimeException e) {
                    log.warn("Could not log the end of the dry run of {}: {}", userId, e.toString());
                }
                registry.deactivate(userId);
                log.info("Dry run of {} turned off by {}", userId, byUserId);
            });
        });
    }

    public Optional<MemberDryRun> state(UUID userId) {
        return dryRuns.findById(userId);
    }

    /** Whether {@code userId}, out of dry run, may switch it back on themself. */
    public boolean canReenable(UUID userId) {
        return grants.existsById(userId);
    }

    /** Those of {@code userIds} who may switch their dry run back on themself, in one query. */
    public Set<UUID> reenableableAmong(Collection<UUID> userIds) {
        Set<UUID> result = new HashSet<>();
        if (userIds.isEmpty()) {
            return result;
        }
        grants.findAllById(userIds).forEach(grant -> result.add(grant.getUserId()));
        return result;
    }

    /** Those of {@code userIds} in dry run, in one query (none when {@code userIds} is empty). */
    public Set<UUID> activeAmong(Collection<UUID> userIds) {
        Set<UUID> result = new HashSet<>();
        if (userIds.isEmpty()) {
            return result;
        }
        dryRuns.findAllById(userIds).forEach(row -> result.add(row.getUserId()));
        return result;
    }

    private void requireMember(UUID userId) {
        if (users.findById(userId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /** Applies the in-memory changes once the DB change is committed, so a rollback never leaves them disagreeing. */
    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
