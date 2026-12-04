package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventStatOptionDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.CustomBindingSave;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The game cards' event rules of the mock, kept in memory per card, with the same refusals as catapult-api. */
class MockGameEvents {

    static final int LIMIT = 10;
    static final List<GameEventStatOptionDto> OPTIONS = List.of(
            new GameEventStatOptionDto("steam", "achievements", "Succès débloqués", true),
            new GameEventStatOptionDto("steam", "total_kills", "Kills", true),
            new GameEventStatOptionDto("xbox", "gamerscore", "Gamerscore (jeu)", true),
            new GameEventStatOptionDto("retroachievements", "points", "Points", true),
            new GameEventStatOptionDto("faceit", "elo", "Elo", true),
            new GameEventStatOptionDto("faceit", "skillLevel", "Niveau FACEIT", true),
            new GameEventStatOptionDto("riot", "solo", "Classé solo/duo", false),
            new GameEventStatOptionDto("osu", "pp", "PP", true));

    private final Map<UUID, List<GameEventRuleDto>> rules = new ConcurrentHashMap<>();

    CustomBindingSave<GameEventRulesStateDto> state(UUID bindingId) {
        return new CustomBindingSave<>(200, new GameEventRulesStateDto(List.copyOf(of(bindingId)), OPTIONS, LIMIT),
                null);
    }

    CustomBindingSave<GameEventRuleDto> add(UUID bindingId, GameEventRuleRequest request) {
        Optional<GameEventStatOptionDto> stat = OPTIONS.stream()
                .filter(option -> option.provider().equals(request.provider())
                        && option.statKey().equals(request.statKey())).findFirst();
        boolean half = (request.threshold() == null) != (request.direction() == null);
        if (stat.isEmpty() || half || request.threshold() != null && !stat.get().numeric()) {
            return new CustomBindingSave<>(400, null, ErrorCode.INVALID);
        }
        List<GameEventRuleDto> card = of(bindingId);
        if (card.size() >= LIMIT) {
            return new CustomBindingSave<>(409, null, ErrorCode.LIMIT_REACHED);
        }
        GameEventRuleDto rule = new GameEventRuleDto(UUID.randomUUID(), request.provider(), request.statKey(),
                stat.get().label(), request.threshold(), request.direction());
        card.add(rule);
        return new CustomBindingSave<>(201, rule, null);
    }

    int delete(UUID bindingId, UUID ruleId) {
        return of(bindingId).removeIf(rule -> rule.id().equals(ruleId)) ? 204 : 404;
    }

    private List<GameEventRuleDto> of(UUID bindingId) {
        return rules.computeIfAbsent(bindingId, id -> new ArrayList<>());
    }
}
