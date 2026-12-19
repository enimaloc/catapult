package fr.enimaloc.catapult.service.template;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.template.StreamTemplateState;
import fr.enimaloc.catapult.domain.title.StreamTitleState;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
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
 * sources, for a member whose experiments are open (read-only, nothing is assigned by an event). Nothing is read
 * that the message doesn't ask for.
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
    private final UserSettingsRepository settingsRepository;
    private final ExperimentService experimentService;
    private final DropsGate dropsGate;
    private final DropsCatalog dropsCatalog;
    private final GuestStarRoster guestStarRoster;
    private final GuestStarConsent guestStarConsent;

    @Value("${app.web-url:http://localhost:8080}")
    private String webUrl;

    /**
     * The values of {@code user}'s event messages. {@code eventGameName}, when the event has a game, is the
     * {@code GAME_NAME} instead of the stream's. Each value is read when a message asks for it, and what it costs
     * (the experiments, the consent, the remembered title) is kept with the stream's state for a second.
     */
    public TemplateValues forEvent(UserAccount user, String eventGameName) {
        return new EventValues(user, states.read(user.getId()), eventGameName);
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
        private final StreamTemplateStates.Read read;
        private final StreamTemplateState state;
        private final String game;

        EventValues(UserAccount user, StreamTemplateStates.Read read, String eventGameName) {
            this.user = user;
            this.read = read;
            this.state = read.state().orElse(null);
            this.game = eventGameName != null ? eventGameName : state == null ? "" : orEmpty(state.getGameName());
        }

        @Override
        public String value(String name) {
            return switch (name) {
                case "GAME_NAME" -> game;
                case "CATEGORY" -> state == null ? "" : orEmpty(state.getCategory());
                case "TITLE" -> state == null ? "" : orEmpty(state.getTitle());
                case "ORIGINAL_TITLE" -> state == null ? "" : originalTitle();
                case "DROP_NAME" -> drop().map(d -> orEmpty(d.name())).orElse("");
                case "DROP_END" -> drop().filter(d -> d.endAt() != null).map(d -> DROP_END.format(d.endAt()))
                        .orElse("");
                case "GUEST_STARS" -> guests();
                case "@GUEST_STARS" -> followsGuests() ? guestStarRoster.mentions(user.getId()).orElse("") : "";
                case "CHANNEL" -> orEmpty(user.getTwitchUsername());
                case "BASE_URL" -> baseUrl();
                default -> null;
            };
        }

        @Override
        public Boolean condition(String name) {
            if (!CONDITIONS.contains(name)) return null;
            // Offline, an event that names its game (a test, an off-stream event) still has one, as GAME_NAME shows,
            // unless it is the member's "no game" category (the one Catapult puts back when a live ends)
            if (state == null) {
                if (game.isBlank()) return false;
                return switch (name) {
                    case "HAS_GAME" -> !noGameCategory();
                    case "IS_NO_GAME" -> noGameCategory();
                    default -> false;
                };
            }
            return switch (name) {
                case "DROP_ENABLED" -> drop().map(d -> !orEmpty(d.name()).isEmpty()).orElse(false);
                case "HAS_GAME" -> !state.isNoGame() && !game.isBlank();
                case "IS_CUSTOM" -> state.isCustom();
                case "IS_INCOMPLETE" -> state.isIncomplete();
                case "IS_NO_GAME" -> state.isNoGame();
                case "HAS_TW" -> state.isTw();
                case "IS_MATURE" -> state.isMature();
                default -> !guests().isEmpty();
            };
        }

        /** Whether the event's game is the member's "no game" category, read once with the state. */
        private boolean noGameCategory() {
            String noGame = read.answer("noGameCategory", () -> settingsRepository.findById(user.getId())
                    .map(UserSettings::getNoGameTwitchGameName).map(String::trim).orElse(""));
            return !noGame.isEmpty() && noGame.equalsIgnoreCase(game.trim());
        }

        /** The drop running on the stream's category, for a member whose drops are open. */
        private Optional<DropCampaign> drop() {
            if (state == null) return Optional.empty();
            boolean open = read.answer("drops", () -> dropsGate.isAvailableReadOnly(user));
            if (!open) return Optional.empty();
            return dropsCatalog.runningFor(user.getTwitchId(), state.getCategoryId()).stream().findFirst();
        }

        /** Whether the Guest Star guests are followed: the experiment open and the member's consent given. */
        private boolean followsGuests() {
            if (state == null) return false;
            boolean open = read.answer("guestStars",
                    () -> experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY));
            return open && read.answer("guestStarConsent", () -> guestStarConsent.hasScope(user));
        }

        private String guests() {
            return followsGuests() ? guestStarRoster.names(user.getId()).orElse("") : "";
        }

        private String baseUrl() {
            String url = orEmpty(webUrl);
            return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        }

        /**
         * The streamer's own title: the one remembered while the title online is still the last Catapult sent, else
         * the title online itself.
         */
        private String originalTitle() {
            String current = orEmpty(state.getTitle());
            Optional<StreamTitleState> remembered = read.answer("titleState",
                    () -> titleStateRepository.findById(user.getId()));
            return remembered.filter(title -> current.equals(title.getLastSentTitle())
                            && title.getOriginalTitle() != null)
                    .map(StreamTitleState::getOriginalTitle)
                    .orElse(current);
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
