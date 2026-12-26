package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Which bindings are of a Steam game an admin advises making private ({@link GameMapping#isSteamPrivateAdvised}).
 * Reads only: the dashboards use it without the notifications {@link SteamPrivateAdviceService} sends.
 */
@Service
@RequiredArgsConstructor
public class SteamPrivateAdviceLookup {

    private final GameMappingRepository mappings;

    /** Whether the binding's game is advised to be made private on Steam (a Steam game with its ID only). */
    public boolean advised(GameBinding binding) {
        if (!isSteam(binding)) return false;
        return mappings.findBySourceTypeAndSourceId(GameBinding.SourceType.STEAM, binding.getSourceId())
                .map(GameMapping::isSteamPrivateAdvised).orElse(false);
    }

    /** The ids of those bindings whose game is advised and whose streamer hasn't said it is done; one query. */
    public Set<UUID> pending(Collection<GameBinding> bindings) {
        Set<String> appIds = bindings.stream().filter(SteamPrivateAdviceLookup::isSteam)
                .map(GameBinding::getSourceId).collect(Collectors.toSet());
        if (appIds.isEmpty()) return Set.of();
        Set<String> advised = mappings
                .findAllBySourceTypeAndSourceIdInAndSteamPrivateAdvisedTrue(GameBinding.SourceType.STEAM, appIds)
                .stream().map(GameMapping::getSourceId).collect(Collectors.toSet());
        return bindings.stream()
                .filter(b -> isSteam(b) && advised.contains(b.getSourceId()) && b.getSteamPrivateAcknowledgedAt() == null)
                .map(GameBinding::getId)
                .collect(Collectors.toSet());
    }

    private static boolean isSteam(GameBinding binding) {
        return binding.getSourceType() == GameBinding.SourceType.STEAM && binding.getSourceId() != null;
    }
}
