package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SteamPrivateAdviceLookupTest {

    @Mock GameMappingRepository mappings;
    @InjectMocks SteamPrivateAdviceLookup lookup;

    private static GameBinding binding(GameBinding.SourceType type, String sourceId) {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setSourceType(type);
        binding.setSourceId(sourceId);
        return binding;
    }

    private static GameMapping mapping(String sourceId, boolean advised) {
        GameMapping mapping = new GameMapping();
        mapping.setSourceType(GameBinding.SourceType.STEAM);
        mapping.setSourceId(sourceId);
        mapping.setSteamPrivateAdvised(advised);
        return mapping;
    }

    @Test
    void advised_steamBindingOfAnAdvisedMapping() {
        GameBinding binding = binding(GameBinding.SourceType.STEAM, "431960");
        when(mappings.findBySourceTypeAndSourceId(GameBinding.SourceType.STEAM, "431960"))
                .thenReturn(Optional.of(mapping("431960", true)));

        assertThat(lookup.advised(binding)).isTrue();
    }

    @Test
    void advised_falseForANotAdvisedMapping() {
        GameBinding binding = binding(GameBinding.SourceType.STEAM, "730");
        when(mappings.findBySourceTypeAndSourceId(GameBinding.SourceType.STEAM, "730"))
                .thenReturn(Optional.of(mapping("730", false)));

        assertThat(lookup.advised(binding)).isFalse();
    }

    @Test
    void advised_falseWithoutQueryForANonSteamOrIdlessBinding() {
        assertThat(lookup.advised(binding(GameBinding.SourceType.XBOX, "123"))).isFalse();
        assertThat(lookup.advised(binding(GameBinding.SourceType.STEAM, null))).isFalse();
        verifyNoInteractions(mappings);
    }

    @Test
    void pending_returnsOnlyUnacknowledgedAdvisedSteamBindings() {
        GameBinding pending = binding(GameBinding.SourceType.STEAM, "431960");
        GameBinding acknowledged = binding(GameBinding.SourceType.STEAM, "431960");
        acknowledged.setSteamPrivateAcknowledgedAt(Instant.parse("2026-12-23T10:00:00Z"));
        GameBinding otherGame = binding(GameBinding.SourceType.STEAM, "730");
        GameBinding xbox = binding(GameBinding.SourceType.XBOX, "431960");
        when(mappings.findAllBySourceTypeAndSourceIdInAndSteamPrivateAdvisedTrue(eq(GameBinding.SourceType.STEAM),
                argThat(ids -> ids.containsAll(Set.of("431960", "730")) && ids.size() == 2)))
                .thenReturn(List.of(mapping("431960", true)));

        Set<UUID> ids = lookup.pending(List.of(pending, acknowledged, otherGame, xbox));

        assertThat(ids).containsExactly(pending.getId());
    }

    @Test
    void pending_emptyInput_noQuery() {
        assertThat(lookup.pending(List.of(binding(GameBinding.SourceType.XBOX, "1")))).isEmpty();
        verify(mappings, org.mockito.Mockito.never())
                .findAllBySourceTypeAndSourceIdInAndSteamPrivateAdvisedTrue(eq(GameBinding.SourceType.STEAM),
                        anyCollection());
    }
}
