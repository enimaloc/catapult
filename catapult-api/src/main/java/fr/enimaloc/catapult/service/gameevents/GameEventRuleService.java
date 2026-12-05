package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventStatOptionDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventRuleRepository;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamStatsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The event rules of the members' game cards: a stat followed (every change sent) or a threshold on it. A rule
 * of a Battle.net variant's parent card also applies to the variant.
 */
@Slf4j
@Service
public class GameEventRuleService {

    private final GameEventRuleRepository rules;
    private final GameBindingRepository bindings;
    private final UserAccountRepository users;
    private final SteamStatsService steam;
    private final GameEventSources sources;
    private final GameEventsProperties properties;
    private final GameEventRouteService routeService;
    private final Clock clock;

    @Autowired
    public GameEventRuleService(GameEventRuleRepository rules, GameBindingRepository bindings,
                                UserAccountRepository users, SteamStatsService steam, GameEventSources sources,
                                GameEventsProperties properties, GameEventRouteService routeService) {
        this(rules, bindings, users, steam, sources, properties, routeService, Clock.systemUTC());
    }

    GameEventRuleService(GameEventRuleRepository rules, GameBindingRepository bindings, UserAccountRepository users,
                         SteamStatsService steam, GameEventSources sources, GameEventsProperties properties,
                         GameEventRouteService routeService, Clock clock) {
        this.rules = rules;
        this.bindings = bindings;
        this.users = users;
        this.steam = steam;
        this.sources = sources;
        this.properties = properties;
        this.routeService = routeService;
        this.clock = clock;
    }

    // Not read-only: the options read a Steam schema through the enrichment cache, whose store a read-only
    // transaction drops without a word (every opening of the panel would then ask Steam again).
    @Transactional
    public GameEventRulesStateDto state(UserAccount user, UUID bindingId) {
        GameBinding binding = card(user, bindingId);
        List<GameEventStatOptionDto> options = options(binding);
        List<GameEventRuleDto> dtos = rules.findByBindingOrderByCreatedAt(binding).stream()
                .map(rule -> dto(rule, options)).toList();
        return new GameEventRulesStateDto(dtos, options, properties.getMaxRulesPerCard());
    }

    @Transactional
    public GameEventRuleDto add(UserAccount user, UUID bindingId, GameEventRuleRequest request) {
        GameBinding binding = card(user, bindingId);
        List<GameEventStatOptionDto> options = options(binding);
        GameEventStatOptionDto stat = options.stream()
                .filter(option -> option.provider().equals(request.provider())
                        && option.statKey().equals(request.statKey()))
                .findFirst()
                .orElseThrow(() -> new ApiProblem(ErrorCode.INVALID, "Unknown stat"));
        RuleSpec.Direction direction = direction(request);
        if (request.threshold() != null && !stat.numeric()) {
            throw new ApiProblem(ErrorCode.INVALID, "A threshold needs a number");
        }
        if (request.threshold() != null && !fits(request.threshold())) {
            throw new ApiProblem(ErrorCode.INVALID, "A threshold of at most 16 digits and 4 decimals");
        }
        users.lockById(user.getId());
        boolean twice = rules.findByBindingOrderByCreatedAt(binding).stream()
                .anyMatch(rule -> same(rule, request.provider(), request.statKey(), request.threshold(), direction));
        if (twice) {
            throw new ApiProblem(ErrorCode.INVALID, "This rule is already on the game");
        }
        if (rules.countByBinding(binding) >= properties.getMaxRulesPerCard()) {
            throw new ApiProblem(ErrorCode.LIMIT_REACHED,
                    "At most " + properties.getMaxRulesPerCard() + " rules on a game");
        }
        GameEventRule rule = new GameEventRule();
        rule.setBinding(binding);
        rule.setProvider(request.provider());
        rule.setStatKey(request.statKey());
        rule.setThreshold(request.threshold());
        rule.setDirection(direction == null ? null : direction.name());
        rule.setCreatedAt(clock.instant());
        GameEventRule saved = rules.save(rule);
        routeService.createRuleLine(saved);
        return dto(saved, options);
    }

    @Transactional
    public void delete(UserAccount user, UUID bindingId, UUID ruleId) {
        GameBinding binding = card(user, bindingId);
        rules.delete(rules.findByIdAndBinding(ruleId, binding)
                .orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown rule")));
    }

    /**
     * The rules that apply to {@code game}, each with its id: its card's and, for a Battle.net variant, its parent
     * card's.
     */
    @Transactional(readOnly = true)
    public List<RuleSpec> rulesFor(UserAccount user, DetectedGame game) {
        List<GameBinding> cards = new ArrayList<>();
        Optional<GameBinding> own = bindings.findByUserAndSourceIdAndSourceType(user, game.getSourceId(),
                game.getSourceType());
        own.ifPresent(cards::add);
        String parentId = own.map(GameBinding::parentSourceId).orElse(null);
        if (parentId != null) {
            bindings.findByUserAndSourceIdAndSourceType(user, parentId, game.getSourceType()).ifPresent(cards::add);
        }
        if (cards.isEmpty()) {
            return List.of();
        }
        List<RuleSpec> specs = new ArrayList<>();
        for (GameEventRule rule : rules.findByBindingIn(cards)) {
            Optional<ProviderKey> provider = ProviderKey.fromWire(rule.getProvider());
            if (provider.isEmpty()) {
                log.debug("Game events: rule {} names an unknown provider", rule.getId());
                continue;
            }
            specs.add(new RuleSpec(rule.getId(), provider.get(), rule.getStatKey(), rule.getThreshold(),
                    rule.getDirection() == null ? null : RuleSpec.Direction.valueOf(rule.getDirection())));
        }
        return specs.stream().map(GameEventRuleService::normalized).toList();
    }

    /**
     * A threshold without trailing zeros. The same rule on two cards stays twice (each has its own line): the diff
     * sends it once, to both.
     */
    private static RuleSpec normalized(RuleSpec spec) {
        if (spec.threshold() == null) {
            return spec;
        }
        java.math.BigDecimal threshold = spec.threshold().stripTrailingZeros();
        return new RuleSpec(spec.id(), spec.provider(), spec.statKey(),
                threshold.scale() < 0 ? threshold.setScale(0) : threshold, spec.direction());
    }

    /** What NUMERIC(20, 4) holds. */
    private static boolean fits(java.math.BigDecimal threshold) {
        java.math.BigDecimal stripped = threshold.stripTrailingZeros();
        return stripped.scale() <= 4 && stripped.precision() - stripped.scale() <= 16;
    }

    private static boolean same(GameEventRule rule, String provider, String statKey, java.math.BigDecimal threshold,
                                RuleSpec.Direction direction) {
        boolean sameThreshold = rule.getThreshold() == null ? threshold == null
                : threshold != null && rule.getThreshold().compareTo(threshold) == 0;
        return rule.getProvider().equals(provider) && rule.getStatKey().equals(statKey) && sameThreshold
                && java.util.Objects.equals(rule.getDirection(), direction == null ? null : direction.name());
    }

    private GameBinding card(UserAccount user, UUID bindingId) {
        return bindings.findByIdAndUser(bindingId, user)
                .orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown game"));
    }

    private static RuleSpec.Direction direction(GameEventRuleRequest request) {
        if ((request.threshold() == null) != (request.direction() == null)) {
            throw new ApiProblem(ErrorCode.INVALID, "A threshold comes with its direction");
        }
        if (request.direction() == null) {
            return null;
        }
        try {
            return RuleSpec.Direction.valueOf(request.direction());
        } catch (IllegalArgumentException e) {
            throw new ApiProblem(ErrorCode.INVALID, "Unknown direction");
        }
    }

    /**
     * The stats a rule of {@code binding} can follow: those of its game's providers (see
     * {@link GameEventSources}) and, for a Steam game, the stats it publishes.
     */
    private List<GameEventStatOptionDto> options(GameBinding binding) {
        Set<ProviderKey> covering = sources.coverage(new DetectedGame(binding.getSourceId(), binding.getSourceType(),
                binding.getSourceName())).providers();
        List<GameEventStatOptionDto> options = new ArrayList<>();
        if (covering.contains(ProviderKey.STEAM) && binding.getSourceId() != null) {
            try {
                steam.schemaStats(binding.getSourceId(), Locale.FRANCE).forEach(stat -> options.add(
                        new GameEventStatOptionDto(ProviderKey.STEAM.wire(), stat.name(), stat.displayName(), true)));
            } catch (RuntimeException e) {
                log.warn("Game events: Steam stats of {} not listed: {}", binding.getSourceId(), e.toString());
            }
        }
        for (ProviderKey provider : covering) {
            NotableStats.of(provider).forEach(stat -> options.add(
                    new GameEventStatOptionDto(provider.wire(), stat.key(), stat.name(), stat.numeric())));
        }
        return List.copyOf(options);
    }

    private static GameEventRuleDto dto(GameEventRule rule, List<GameEventStatOptionDto> options) {
        String name = options.stream()
                .filter(option -> option.provider().equals(rule.getProvider())
                        && option.statKey().equals(rule.getStatKey()))
                .map(GameEventStatOptionDto::label).findFirst()
                .or(() -> ProviderKey.fromWire(rule.getProvider())
                        .flatMap(provider -> NotableStats.find(provider, rule.getStatKey())).map(NotableStats.Stat::name))
                .orElse(rule.getStatKey());
        return new GameEventRuleDto(rule.getId(), rule.getProvider(), rule.getStatKey(), name, rule.getThreshold(),
                rule.getDirection());
    }
}
