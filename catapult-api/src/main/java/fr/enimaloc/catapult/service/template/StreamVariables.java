package fr.enimaloc.catapult.service.template;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.template.StreamTemplateState;
import fr.enimaloc.catapult.domain.title.StreamTitleState;
import fr.enimaloc.catapult.repository.title.StreamTitleStateRepository;
import fr.enimaloc.catapult.service.drops.DropCampaign;
import fr.enimaloc.catapult.service.drops.DropsCatalog;
import fr.enimaloc.catapult.service.drops.DropsGate;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.service.gueststar.GuestStarConsent;
import fr.enimaloc.catapult.service.gueststar.GuestStarRoster;
import fr.enimaloc.catapult.service.title.StreamTitleService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * The stream's variables and named conditions for an event message (Twitchat, Discord), read from the state
 * remembered for the channel ({@link StreamTemplateStates}, kept a second at most) and never from Twitch: a burst of
 * events costs one read. Without a live stream every stream value is empty and every stream condition false;
 * {@code CHANNEL} and {@code BASE_URL} are always there. The drops and the Guest Star guests are read at their
 * sources, for a member whose experiments are open (read-only, nothing is assigned by an event).
 */
@Service
@RequiredArgsConstructor
public class StreamVariables {

    private static final DateTimeFormatter DROP_END =
            DateTimeFormatter.ofPattern("dd/MM").withZone(ZoneId.of("Europe/Paris"));
    private static final Set<String> CONDITIONS = Set.of("DROP_ENABLED", "HAS_GAME", "IS_CUSTOM", "IS_INCOMPLETE",
            "IS_NO_GAME", "HAS_TW", "IS_MATURE", "HAS_GUEST_STARS");

    private final StreamTemplateStates states;
    private final StreamTitleStateRepository titleStateRepository;
    private final ExperimentService experimentService;
    private final DropsGate dropsGate;
    private final DropsCatalog dropsCatalog;
    private final GuestStarRoster guestStarRoster;
    private final GuestStarConsent guestStarConsent;

    @Value("${app.web-url:http://localhost:8080}")
    private String webUrl;

    /**
     * The values of {@code user}'s event messages. {@code eventGameName}, when the event has a game, is the
     * {@code GAME_NAME} instead of the stream's.
     */
    public TemplateValues forEvent(UserAccount user, String eventGameName) {
        Optional<StreamTemplateState> state = states.find(user.getId());
        return new EventValues(user, state.orElse(null), eventGameName);
    }

    /**
     * The experiments ({@link TemplateCatalog#DROPS_EXPERIMENT}, {@link TemplateCatalog#GUEST_STARS_EXPERIMENT})
     * open to {@code user}'s event messages: the ones {@link #forEvent} reads its values under, for a save to accept
     * their variables. Read-only, never assigns.
     */
    public Set<String> openExperiments(UserAccount user) {
        Set<String> open = new HashSet<>();
        if (dropsGate.isAvailableReadOnly(user)) open.add(TemplateCatalog.DROPS_EXPERIMENT);
        if (experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)) {
            open.add(TemplateCatalog.GUEST_STARS_EXPERIMENT);
        }
        return Set.copyOf(open);
    }

    private final class EventValues implements TemplateValues {
        private final UserAccount user;
        private final StreamTemplateState state;
        private final String game;
        private final String channel;
        private final String baseUrl;
        private final String dropName;
        private final String dropEnd;
        private final String guests;
        private final String mentions;
        private Optional<String> original;

        EventValues(UserAccount user, StreamTemplateState state, String eventGameName) {
            this.user = user;
            this.state = state;
            this.game = eventGameName != null ? eventGameName : state == null ? "" : orEmpty(state.getGameName());
            this.channel = orEmpty(user.getTwitchUsername());
            String url = orEmpty(webUrl);
            this.baseUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
            DropCampaign drop = state != null && dropsGate.isAvailableReadOnly(user)
                    ? dropsCatalog.runningFor(user.getTwitchId(), state.getCategoryId()).stream().findFirst()
                            .orElse(null)
                    : null;
            this.dropName = drop == null ? "" : orEmpty(drop.name());
            this.dropEnd = drop == null || drop.endAt() == null ? "" : DROP_END.format(drop.endAt());
            boolean followsGuests = state != null
                    && experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)
                    && guestStarConsent.hasScope(user);
            this.guests = followsGuests ? guestStarRoster.names(user.getId()).orElse("") : "";
            this.mentions = followsGuests ? guestStarRoster.mentions(user.getId()).orElse("") : "";
        }

        @Override
        public String value(String name) {
            return switch (name) {
                case "GAME_NAME" -> game;
                case "CATEGORY" -> state == null ? "" : orEmpty(state.getCategory());
                case "TITLE" -> state == null ? "" : orEmpty(state.getTitle());
                case "ORIGINAL_TITLE" -> state == null ? "" : originalTitle();
                case "DROP_NAME" -> dropName;
                case "DROP_END" -> dropEnd;
                case "GUEST_STARS" -> guests;
                case "@GUEST_STARS" -> mentions;
                case "CHANNEL" -> channel;
                case "BASE_URL" -> baseUrl;
                default -> null;
            };
        }

        @Override
        public Boolean condition(String name) {
            if (!CONDITIONS.contains(name)) return null;
            if (state == null) return false;
            return switch (name) {
                case "DROP_ENABLED" -> !dropName.isEmpty();
                case "HAS_GAME" -> !state.isNoGame() && !game.isBlank();
                case "IS_CUSTOM" -> state.isCustom();
                case "IS_INCOMPLETE" -> state.isIncomplete();
                case "IS_NO_GAME" -> state.isNoGame();
                case "HAS_TW" -> state.isTw();
                case "IS_MATURE" -> state.isMature();
                default -> !guests.isEmpty();
            };
        }

        /**
         * The streamer's own title, read when a message uses it: the one remembered while the title online is still
         * the last Catapult sent, else the title online itself.
         */
        private String originalTitle() {
            if (original == null) {
                String current = orEmpty(state.getTitle());
                original = Optional.of(titleStateRepository.findById(user.getId())
                        .filter(remembered -> current.equals(remembered.getLastSentTitle())
                                && remembered.getOriginalTitle() != null)
                        .map(StreamTitleState::getOriginalTitle)
                        .orElse(current));
            }
            return original.get();
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
