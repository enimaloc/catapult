package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.event.ChannelUpdatedEvent;
import fr.enimaloc.catapult.event.RaidRecapEvent;
import fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent;
import fr.enimaloc.catapult.event.battlenet.BattleNetLinkEvent;
import fr.enimaloc.catapult.event.binding.CustomBindingsUpdatedEvent;
import fr.enimaloc.catapult.event.epic.EpicLinkEvent;
import fr.enimaloc.catapult.event.blizzard.BlizzardAccountChangedEvent;
import fr.enimaloc.catapult.event.faceit.FaceitAccountChangedEvent;
import fr.enimaloc.catapult.event.bungie.BungieAccountChangedEvent;
import fr.enimaloc.catapult.event.chess.ChessAccountChangedEvent;
import fr.enimaloc.catapult.event.osu.OsuAccountChangedEvent;
import fr.enimaloc.catapult.event.hypixel.HypixelAccountChangedEvent;
import fr.enimaloc.catapult.event.supercell.SupercellAccountChangedEvent;
import fr.enimaloc.catapult.event.retroachievements.RetroAchievementsAccountChangedEvent;
import fr.enimaloc.catapult.event.riot.RiotAccountChangedEvent;
import fr.enimaloc.catapult.event.speedrun.SpeedrunAccountChangedEvent;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiClient;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live updates for /channel/{username} over Server-Sent Events: every {@link ChannelUpdatedEvent}
 * published for a channel goes to that channel's open streams, named after the event's class
 * (e.g. {@code GameChangedEvent}) with the event itself as JSON data. channel-events.js patches
 * the page from it (see visibility.js) instead of re-fetching the fragment. Logged-in sessions
 * only, a few streams each (see {@link SessionStreams}), and only for a channel their member owns
 * or moderates (see {@link SessionChannels}): its events tell what the dashboard does. A channel is
 * named by its login, whatever its case. The streams are written by {@link SseStreams}, which also
 * closes them after a while and when their session logs out. What only the channel's owner sees
 * (the custom bindings' list) goes to the streams its owner opened alone: a moderator's get the
 * event without it ({@link #forModerators}).
 */
@Slf4j
@RestController
public class ChannelEventStreamController {
    private final ApiService apiService;
    private final SseStreams sse;
    /** The open streams by channel login, lower case; a channel without any is not kept. */
    private final Map<String, List<SseEmitter>> emittersByUsername = new ConcurrentHashMap<>();
    /** The streams opened by the channel's owner, as their session's login told when subscribing. */
    private final Set<SseEmitter> ownerEmitters = ConcurrentHashMap.newKeySet();
    private final SessionStreams streams;

    public ChannelEventStreamController(ApiService apiService, SseStreams sse) {
        this.apiService = apiService;
        this.sse = sse;
        streams = sse.sessionStreams("channel");
    }

    @GetMapping(value = "/events/channel/{username}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> subscribe(@PathVariable String username, HttpServletRequest request) {
        HttpSession session = SessionStreams.loggedIn(request);
        if (session == null) {
            streams.refused("unauthenticated");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!SessionChannels.canFollow(session, username, apiService)) {
            streams.refused("forbidden");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        String sessionId = session.getId();
        String channel = key(username);
        SseEmitter emitter = SseStreams.emitter();
        String login = ApiClient.currentLogin();
        if (login != null && channel.equals(key(login))) {
            ownerEmitters.add(emitter);
        }
        // Added within compute: remove() drops an emptied list atomically too.
        emittersByUsername.compute(channel, (name, list) -> {
            List<SseEmitter> emitters = list == null ? new CopyOnWriteArrayList<>() : list;
            emitters.add(emitter);
            return emitters;
        });
        sse.open(emitter, () -> remove(sessionId, channel, emitter));
        streams.open(sessionId, emitter);
        return ResponseEntity.ok().header("X-Accel-Buffering", "no").body(emitter);
    }

    @EventListener
    public void onChannelUpdated(ChannelUpdatedEvent event) {
        if (event.username() == null) return;
        String name = event.getClass().getSimpleName();
        ChannelUpdatedEvent forModerators = forModerators(event);
        for (SseEmitter emitter : emittersByUsername.getOrDefault(key(event.username()), List.of())) {
            ChannelUpdatedEvent payload = ownerEmitters.contains(emitter) ? event : forModerators;
            if (payload != null) sse.send(emitter, name, payload);
        }
    }

    /**
     * {@code event} as a moderator's stream gets it: without the custom bindings, which catapult-api shows the
     * owner alone (their page has no list to update). Null when they get nothing at
     * all: the Battle.net, Ankama and Epic links and the speedrun.com, RetroAchievements, Blizzard, Bungie, Riot, FACEIT, chess, osu!, Hypixel and Supercell accounts, whose names and
     * card are the owner's alone, and the recap of a raid on the channel, private to its owner.
     */
    static ChannelUpdatedEvent forModerators(ChannelUpdatedEvent event) {
        if (event instanceof BattleNetLinkEvent || event instanceof AnkamaLinkEvent || event instanceof EpicLinkEvent
                || event instanceof SpeedrunAccountChangedEvent
                || event instanceof RetroAchievementsAccountChangedEvent
                || event instanceof BlizzardAccountChangedEvent
                || event instanceof BungieAccountChangedEvent
                || event instanceof RiotAccountChangedEvent
                || event instanceof FaceitAccountChangedEvent
                || event instanceof ChessAccountChangedEvent
                || event instanceof OsuAccountChangedEvent
                || event instanceof HypixelAccountChangedEvent
                || event instanceof SupercellAccountChangedEvent
                || event instanceof RaidRecapEvent) {
            return null;
        }
        return event instanceof CustomBindingsUpdatedEvent updated ? new CustomBindingsUpdatedEvent(updated.username())
                : event;
    }

    private static String key(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    private void remove(String sessionId, String channel, SseEmitter emitter) {
        streams.closed(sessionId, emitter);
        ownerEmitters.remove(emitter);
        emittersByUsername.computeIfPresent(channel, (name, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }

    @EventListener
    public void onContextClosed(ContextClosedEvent event) {
        emittersByUsername.values()
                .stream()
                .flatMap(Collection::stream)
                .forEach(sse::close);
    }
}
