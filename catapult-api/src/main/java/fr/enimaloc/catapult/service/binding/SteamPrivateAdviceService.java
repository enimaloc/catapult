package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.common.dto.notification.Severity;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.notification.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Tells streamers to make private on Steam a game an admin advises it for: Steam then stops reporting it as the game
 * being played. Each is told once per game, until they say it is done; told again when Steam reports it past
 * {@link #REARM_GRACE} after that (so it isn't private). Never changes the detection.
 */
@Slf4j
@Service
public class SteamPrivateAdviceService {

    /** How long Steam may still report a game just made private before it counts as not done. */
    public static final Duration REARM_GRACE = Duration.ofMinutes(10);

    private final SteamPrivateAdviceLookup lookup;
    private final GameBindingRepository bindings;
    private final NotificationService notifications;
    private final Clock clock;

    @Autowired
    public SteamPrivateAdviceService(SteamPrivateAdviceLookup lookup, GameBindingRepository bindings,
                                     NotificationService notifications) {
        this(lookup, bindings, notifications, Clock.systemUTC());
    }

    SteamPrivateAdviceService(SteamPrivateAdviceLookup lookup, GameBindingRepository bindings,
                              NotificationService notifications, Clock clock) {
        this.lookup = lookup;
        this.bindings = bindings;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** Steam reported the binding's game: its streamer is told, the first time or when they said it was done. */
    @Transactional
    public void onDetected(GameBinding binding) {
        if (binding.getId() == null || !lookup.advised(binding)) return;
        Instant now = clock.instant();
        Instant acknowledged = binding.getSteamPrivateAcknowledgedAt();
        boolean rearm = acknowledged != null && now.isAfter(acknowledged.plus(REARM_GRACE));
        boolean firstTime = binding.getSteamPrivateNotifiedAt() == null && acknowledged == null;
        if (!rearm && !firstTime) return;
        if (rearm) {
            log.info("Binding {} — '{}' reported by Steam after being said private: advising again",
                    binding.getId(), binding.getSourceName());
            binding.setSteamPrivateAcknowledgedAt(null);
        }
        if (tell(binding, now) || rearm) bindings.save(binding);
    }

    /** The game was just advised: every streamer with it, never told and not done, is told. Returns how many. */
    @Transactional
    public int notifyExisting(String steamAppId) {
        Instant now = clock.instant();
        int told = 0;
        for (GameBinding binding : bindings.findAllBySourceTypeAndSourceId(GameBinding.SourceType.STEAM, steamAppId)) {
            if (binding.getSteamPrivateNotifiedAt() != null || binding.getSteamPrivateAcknowledgedAt() != null) continue;
            if (tell(binding, now)) {
                bindings.save(binding);
                told++;
            }
        }
        log.info("Steam game {} advised private: {} streamer(s) told", steamAppId, told);
        return told;
    }

    /** The streamer says the game is now private; false when the binding isn't theirs or its game isn't advised. */
    @Transactional
    public boolean acknowledge(UserAccount channel, UUID bindingId) {
        return bindings.findByIdAndUser(bindingId, channel)
                .filter(lookup::advised)
                .map(binding -> {
                    binding.setSteamPrivateAcknowledgedAt(clock.instant());
                    bindings.save(binding);
                    return true;
                })
                .orElse(false);
    }

    /** Sends the notification; stamped only when sent, so a failure is told again at the next detection. */
    private boolean tell(GameBinding binding, Instant now) {
        UserAccount owner = binding.getUser();
        String login = owner.getTwitchUsername() == null ? "" : owner.getTwitchUsername().toLowerCase(Locale.ROOT);
        try {
            notifications.create(new NotificationService.CreateRequest("Jeu à passer en privé sur Steam",
                    "Steam signale « " + binding.getSourceName() + " » comme jeu en cours, ce qui peut fausser la "
                            + "détection de Catapult. Dans ta bibliothèque Steam, fais un clic droit sur le jeu → Gérer → "
                            + "Marquer comme privé, puis clique « C'est fait » sur ton tableau de bord.",
                    Severity.WARNING, "/channel/" + login, "Voir mon tableau de bord", null, owner.getId()), owner);
        } catch (RuntimeException e) {
            log.warn("Could not tell user {} to make Steam game {} private", owner.getId(), binding.getSourceId(), e);
            return false;
        }
        binding.setSteamPrivateNotifiedAt(now);
        return true;
    }
}
