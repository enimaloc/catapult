package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.api.error.TemplateInvalidException;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.template.LegacyTemplates;
import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadRenderer;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadValidator;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.twitchat.TwitchatEventAction;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.domain.twitchat.TwitchatPayloadMode;
import fr.enimaloc.catapult.domain.twitchat.TwitchatWidgetSettings;
import fr.enimaloc.catapult.repository.twitchat.TwitchatEventActionRepository;
import fr.enimaloc.catapult.repository.twitchat.TwitchatWidgetSettingsRepository;
import fr.enimaloc.catapult.service.template.StreamVariables;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The payloads each Catapult event sends to Twitchat, per account. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TwitchatEventActionService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Payloads one event may send: far more than a real setup needs, few enough to bound a save. */
    static final int MAX_ACTIONS_PER_EVENT = 20;
    /** Characters of one payload's dataJson. */
    static final int MAX_DATA_JSON_LENGTH = 32_768;
    // Read raw: the legacy preset entities are gone, their tables only await a later drop.
    private static final String ACTIVE_PRESETS = """
            SELECT ap.event_type, p.payload_json
            FROM twitchat_active_preset ap JOIN twitchat_payload_preset p ON p.id = ap.preset_id
            WHERE ap.user_id = ?""";

    // to_regclass is Postgres-only (not H2): this service is only unit-tested with a mocked JdbcTemplate.
    // Checking first avoids a failing statement, which would abort the surrounding Postgres transaction.
    private static final String LEGACY_TABLES_EXIST = """
            SELECT to_regclass('public.twitchat_active_preset') IS NOT NULL
               AND to_regclass('public.twitchat_payload_preset') IS NOT NULL""";

    // Active presets first: they reference the presets
    private static final String DELETE_ACTIVE_PRESETS = "DELETE FROM twitchat_active_preset WHERE user_id = ?";
    private static final String DELETE_PRESETS = "DELETE FROM twitchat_payload_preset WHERE user_id = ?";

    private final TwitchatEventActionRepository repository;
    private final TwitchatWidgetSettingsRepository widgetSettingsRepository;
    private final JdbcTemplate jdbc;
    private final TwitchatPayloadValidator validator;
    private final StreamVariables streamVariables;

    /** Every event, in declaration order, with its payloads (possibly none). */
    public Map<TwitchatNotificationEventType, List<TwitchatEventAction>> all(UserAccount user) {
        Map<TwitchatNotificationEventType, List<TwitchatEventAction>> byEvent = new EnumMap<>(TwitchatNotificationEventType.class);
        for (TwitchatNotificationEventType type : TwitchatNotificationEventType.values()) {
            byEvent.put(type, new ArrayList<>());
        }
        repository.findByUserOrderByPositionAsc(user).forEach(action -> byEvent.get(action.getEventType()).add(action));
        return byEvent;
    }

    public List<TwitchatEventAction> enabledActions(UserAccount user, TwitchatNotificationEventType type) {
        return repository.findByUserAndEventTypeAndEnabledTrueOrderByPositionAsc(user, type);
    }

    /**
     * Refuses the list of {@code user}'s payloads for {@code type}: {@link #validate(List)}, then a
     * {@link TemplateInvalidException} listing what the template language refuses in their strings, keys
     * included, in the event's scope and {@code user}'s experiments — each problem's path is its payload's
     * index then the JSON path in its data ({@code $[1].message}).
     */
    public void validate(UserAccount user, TwitchatNotificationEventType type, List<TwitchatEventActionDto> payloads) {
        validate(payloads);
        TemplateScope scope = TemplateCatalog.eventForTwitchat(type.name())
                .forExperiments(streamVariables.openExperiments(user));
        List<PathProblem> problems = new ArrayList<>();
        for (int i = 0; i < payloads.size(); i++) {
            String index = "$[" + i + "]";
            validator.checkTemplates(validator.parse(payloads.get(i).dataJson()), scope).forEach(problem ->
                    problems.add(new PathProblem(index + problem.path().substring(1), problem.problem())));
        }
        if (!problems.isEmpty()) {
            throw new TemplateInvalidException(problems);
        }
    }

    /**
     * Refuses the list (a 400 with each error) when a payload is invalid, missing or too large,
     * or when there are more than {@value #MAX_ACTIONS_PER_EVENT}: checked before anything is
     * parsed or stored.
     */
    public void validate(List<TwitchatEventActionDto> payloads) {
        List<TwitchatValidationError> errors = new ArrayList<>();
        if (payloads.size() > MAX_ACTIONS_PER_EVENT) {
            errors.add(new TwitchatValidationError(MAX_ACTIONS_PER_EVENT, "action",
                    "At most " + MAX_ACTIONS_PER_EVENT + " payloads per event"));
            throw new TwitchatValidationException(errors);
        }
        for (int i = 0; i < payloads.size(); i++) {
            TwitchatEventActionDto payload = payloads.get(i);
            if (payload == null) {
                errors.add(new TwitchatValidationError(i, "action", "Missing payload"));
            } else if (payload.dataJson() != null && payload.dataJson().length() > MAX_DATA_JSON_LENGTH) {
                errors.add(new TwitchatValidationError(i, "dataJson",
                        "At most " + MAX_DATA_JSON_LENGTH + " characters"));
            }
        }
        if (errors.isEmpty()) {
            errors.addAll(validator.validate(payloads));
        }
        if (!errors.isEmpty()) {
            throw new TwitchatValidationException(errors);
        }
    }

    /**
     * Replaces an event's whole list, in the given order; nothing changes when one payload is
     * invalid or refused for its template language ({@link #validate(UserAccount, TwitchatNotificationEventType, List)}).
     */
    @Transactional
    public void replace(UserAccount user, TwitchatNotificationEventType type, List<TwitchatEventActionDto> payloads) {
        validate(user, type, payloads);
        repository.deleteAllOfEvent(user, type);
        Instant now = Instant.now();
        for (int i = 0; i < payloads.size(); i++) {
            TwitchatEventActionDto payload = payloads.get(i);
            repository.save(newAction(user, type, i, payload.action(), TwitchatPayloadMode.valueOf(payload.mode()),
                    payload.dataJson(), payload.enabled(), now));
        }
    }

    /**
     * Deletes everything the account has here, legacy presets included: an account whose
     * widget was never enabled still has its presets, unconverted, and their foreign keys
     * would block deleting the account.
     */
    @Transactional
    public void deleteAllOfUser(UserAccount user) {
        repository.deleteAllOfUser(user);
        if (legacyTablesExist()) {
            jdbc.update(DELETE_ACTIVE_PRESETS, user.getId());
            jdbc.update(DELETE_PRESETS, user.getId());
        }
    }

    public Map<String, Object> parseData(String dataJson) {
        return validator.parse(dataJson);
    }

    /**
     * Gives the account its starting payloads, once: each formerly notifying event gets its
     * active legacy preset converted, else its default notification. Skipped when the account
     * already has payloads (it's then only marked done).
     */
    @Transactional
    public void ensureInitialized(UserAccount user) {
        TwitchatWidgetSettings settings = widgetSettingsRepository.findById(user.getId()).orElse(null);
        if (settings == null || settings.isEventActionsInitialized()) {
            return;
        }
        if (!repository.existsByUser(user)) {
            Map<TwitchatNotificationEventType, String> presets = activePresets(user.getId());
            Instant now = Instant.now();
            for (TwitchatNotificationEventType type : TwitchatEventDefaults.SEEDED) {
                Map<String, Object> data = presets.containsKey(type)
                        ? TwitchatEventDefaults.fromLegacyPreset(type, converted(user, type, legacy(presets.get(type))))
                        : TwitchatEventDefaults.chatMessage(type);
                repository.save(newAction(user, type, 0, TwitchatPayloadRenderer.CHAT_MESSAGE, TwitchatPayloadMode.FORM,
                        JSON.writeValueAsString(data), true, now));
            }
        }
        settings.setEventActionsInitialized(true);
        widgetSettingsRepository.save(settings);
    }

    /**
     * Gives an account opting in to notifications in Twitchat the NOTIFICATION payload, when it
     * has none: accounts initialized before that event existed never got it. One not initialized
     * yet gets it with the others from {@link #ensureInitialized}.
     */
    @Transactional
    public void ensureNotificationPayload(UserAccount user) {
        ensurePayload(user, TwitchatNotificationEventType.NOTIFICATION);
    }

    /**
     * Gives an initialized account the default payload of {@code type} when it has none for it:
     * accounts initialized before that event existed never got it. One not initialized yet gets
     * it with the others from {@link #ensureInitialized}.
     */
    @Transactional
    public void ensurePayload(UserAccount user, TwitchatNotificationEventType type) {
        TwitchatWidgetSettings settings = widgetSettingsRepository.findById(user.getId()).orElse(null);
        if (settings == null || !settings.isEventActionsInitialized() || repository.existsByUserAndEventType(user, type)) {
            return;
        }
        repository.save(newAction(user, type, 0, TwitchatPayloadRenderer.CHAT_MESSAGE, TwitchatPayloadMode.FORM,
                JSON.writeValueAsString(TwitchatEventDefaults.chatMessage(type)), true, Instant.now()));
    }

    private Map<TwitchatNotificationEventType, String> activePresets(UUID userId) {
        Map<TwitchatNotificationEventType, String> presets = new EnumMap<>(TwitchatNotificationEventType.class);
        try {
            if (!legacyTablesExist()) {
                return presets;
            }
            jdbc.query(ACTIVE_PRESETS, rs -> {
                String eventType = rs.getString("event_type");
                try {
                    presets.put(TwitchatNotificationEventType.valueOf(eventType), rs.getString("payload_json"));
                } catch (IllegalArgumentException e) {
                    log.warn("Skipping legacy Twitchat preset of unknown event {} for {}", eventType, userId);
                }
            }, userId);
        } catch (DataAccessException e) {
            log.debug("No legacy Twitchat presets to convert for {}: {}", userId, e.getMessage());
        }
        return presets;
    }

    private boolean legacyTablesExist() {
        try {
            return Boolean.TRUE.equals(jdbc.queryForObject(LEGACY_TABLES_EXIST, Boolean.class));
        } catch (DataAccessException e) {
            log.debug("Legacy Twitchat preset tables not checked: {}", e.getMessage());
            return false;
        }
    }

    private Map<String, Object> legacy(String payloadJson) {
        try {
            return validator.parse(payloadJson);
        } catch (IllegalArgumentException e) {
            return Map.of();
        }
    }

    /**
     * A legacy preset's texts in the template language: written with the old event names, they render as they did
     * (V146 converted the stored payloads, the presets of accounts not initialized yet are converted here).
     */
    private static Map<String, Object> converted(UserAccount user, TwitchatNotificationEventType type,
                                                 Map<String, Object> preset) {
        LegacyTemplates.DataConversion conversion =
                LegacyTemplates.convertData(preset, LegacyTemplates.twitchatNames(type.name()));
        if (conversion.unconvertible() > 0) {
            log.warn("{} string(s) of the legacy {} Twitchat preset of {} left as they were (their render couldn't "
                    + "be kept)", conversion.unconvertible(), type, user.getId());
        }
        return conversion.data();
    }

    private static TwitchatEventAction newAction(UserAccount user, TwitchatNotificationEventType type, int position,
                                                 String action, TwitchatPayloadMode mode, String dataJson,
                                                 boolean enabled, Instant now) {
        TwitchatEventAction entity = new TwitchatEventAction();
        entity.setId(UUID.randomUUID());
        entity.setUser(user);
        entity.setEventType(type);
        entity.setPosition(position);
        entity.setAction(action);
        entity.setMode(mode);
        entity.setDataJson(dataJson);
        entity.setEnabled(enabled);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return entity;
    }
}
