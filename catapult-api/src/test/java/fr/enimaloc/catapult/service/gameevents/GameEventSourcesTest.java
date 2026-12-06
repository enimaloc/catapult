package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GameEventSourcesTest {

    private final IgdbService igdb = mock(IgdbService.class);
    private final GameMappingRepository mappings = mock(GameMappingRepository.class);
    private final StatsReader steam = mock(StatsReader.class);
    private final StatsReader ra = mock(StatsReader.class);
    private final DetectedGame retroArch = new DetectedGame("1118310", GameBinding.SourceType.STEAM, "RetroArch");
    private GameEventSources sources;

    @BeforeEach
    void setUp() {
        when(steam.provider()).thenReturn(ProviderKey.STEAM);
        when(ra.provider()).thenReturn(ProviderKey.RETROACHIEVEMENTS);
        when(steam.covers(any(), any())).thenReturn(true);
        when(igdb.resolveDetected(any(), any(), any())).thenReturn(Optional.of(new IgdbService.IgdbGame("1905",
                "RetroArch")));
        when(mappings.findBySourceTypeAndSourceId(any(), any())).thenReturn(Optional.empty());
        sources = new GameEventSources(List.of(steam, ra), igdb, mappings);
    }

    private GameMapping mapping(boolean overridden, String... providers) {
        GameMapping mapping = new GameMapping();
        mapping.setEventProvidersOverridden(overridden);
        mapping.getEventProviders().addAll(Set.of(providers));
        when(mappings.findBySourceTypeAndSourceId(GameBinding.SourceType.STEAM, "1118310"))
                .thenReturn(Optional.of(mapping));
        return mapping;
    }

    @Test
    void withoutAnAdminChoice_theReadersThatCoverTheGame() {
        mapping(false, "retroachievements");

        GameEventSources.Coverage coverage = sources.coverage(retroArch);

        assertThat(coverage.providers()).containsExactly(ProviderKey.STEAM);
        assertThat(coverage.igdbId()).isEqualTo("1905");
    }

    @Test
    void theAdminsChoiceReplacesThem_evenWithASourceThatWouldNotCoverTheGame() {
        mapping(true, "retroachievements");

        assertThat(sources.coverage(retroArch).providers()).containsExactly(ProviderKey.RETROACHIEVEMENTS);
    }

    @Test
    void anEmptyChoiceMeansNoSource_andAnUnknownNameIsLeftOut() {
        mapping(true);
        assertThat(sources.coverage(retroArch).providers()).isEmpty();

        mapping(true, "gog", "steam");
        assertThat(sources.coverage(retroArch).providers()).containsExactly(ProviderKey.STEAM);
    }

    @Test
    void anIgdbOutageKeepsTheSourcesThatNeedNoIgdbId() {
        when(igdb.resolveDetected(any(), any(), any())).thenThrow(new IllegalStateException("igdb down"));

        GameEventSources.Coverage coverage = sources.coverage(retroArch);

        assertThat(coverage.igdbId()).isNull();
        assertThat(coverage.providers()).containsExactly(ProviderKey.STEAM);
    }

    @Test
    void theAdminsAreOfferedExactlyTheKnownProviders() {
        assertThat(fr.enimaloc.catapult.common.dto.gameevents.GameEventProviders.NAMES.keySet())
                .containsExactly(java.util.Arrays.stream(ProviderKey.values()).filter(ProviderKey::polled)
                        .map(ProviderKey::wire).toArray(String[]::new));
    }

    @Test
    void aMappingNamingTheLiveSourceLeavesItOut() {
        mapping(true, "gsi", "steam");

        assertThat(sources.coverage(retroArch).providers()).containsExactly(ProviderKey.STEAM);
    }
}
