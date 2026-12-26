package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Moves a binding, and the global mapping, from a source id a provider no longer gives to the one it gives now, so a
 * change of identifier keeps the member's settings instead of starting a new binding. Each user and id is checked
 * once per process: afterwards the detection costs nothing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SourceIdMigration {

    private final GameBindingRepository bindings;
    private final GameMappingRepository mappings;
    private final Set<String> checked = ConcurrentHashMap.newKeySet();

    /**
     * Gives {@code currentId} to the member's binding stored under one of {@code legacyIds} (the most recently
     * updated if several), and to the mapping stored under one of them. Nothing moves when {@code currentId} already
     * has its own. Never throws: a failure is logged and tried again on the next detection.
     */
    @Transactional
    public void adopt(UserAccount user, GameBinding.SourceType type, String currentId, Collection<String> legacyIds) {
        if (user == null || user.getId() == null || currentId == null) {
            return;
        }
        List<String> legacy = legacyIds.stream().filter(Objects::nonNull).filter(id -> !id.equals(currentId))
            .distinct().toList();
        if (legacy.isEmpty()) {
            return;
        }
        String bindingKey = user.getId() + "|" + type + "|" + currentId;
        String mappingKey = type + "|" + currentId;
        try {
            if (!checked.contains(bindingKey)) {
                adoptBinding(user, type, currentId, legacy);
                checked.add(bindingKey);
            }
            if (!checked.contains(mappingKey)) {
                adoptMapping(type, currentId, legacy);
                checked.add(mappingKey);
            }
        } catch (RuntimeException e) {
            log.warn("Could not move the {} source {} of user {} to {}: {}", type, legacy, user.getId(), currentId,
                e.getMessage());
        }
    }

    private void adoptBinding(UserAccount user, GameBinding.SourceType type, String currentId, List<String> legacy) {
        if (bindings.findByUserAndSourceIdAndSourceType(user, currentId, type).isPresent()) {
            return;
        }
        Optional<GameBinding> previous = bindings.findByUserAndSourceTypeAndSourceIdIn(user, type, legacy).stream()
            .max(Comparator.comparing(GameBinding::getUpdatedAt, Comparator.nullsFirst(Comparator.naturalOrder())));
        previous.ifPresent(binding -> {
            log.info("Moving the {} binding {} of user {} from source {} to {}", type, binding.getId(), user.getId(),
                binding.getSourceId(), currentId);
            binding.setSourceId(currentId);
            binding.setUpdatedAt(Instant.now());
            bindings.save(binding);
        });
    }

    private void adoptMapping(GameBinding.SourceType type, String currentId, List<String> legacy) {
        if (mappings.findBySourceTypeAndSourceId(type, currentId).isPresent()) {
            return;
        }
        for (String id : legacy) {
            Optional<GameMapping> mapping = mappings.findBySourceTypeAndSourceId(type, id);
            if (mapping.isPresent()) {
                log.info("Moving the {} mapping {} from source {} to {}", type, mapping.get().getId(), id, currentId);
                mapping.get().setSourceId(currentId);
                mappings.save(mapping.get());
                return;
            }
        }
    }
}
