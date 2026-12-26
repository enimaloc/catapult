package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static fr.enimaloc.catapult.domain.binding.GameBinding.SourceType.XBOX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SourceIdMigrationTest {

    @Mock private GameBindingRepository bindings;
    @Mock private GameMappingRepository mappings;
    @InjectMocks private SourceIdMigration migration;

    private UserAccount user;

    @BeforeEach
    void setup() {
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        when(bindings.findByUserAndSourceIdAndSourceType(any(), anyString(), any())).thenReturn(Optional.empty());
        when(bindings.findByUserAndSourceTypeAndSourceIdIn(any(), any(), anyCollection())).thenReturn(List.of());
        when(mappings.findBySourceTypeAndSourceId(any(), anyString())).thenReturn(Optional.empty());
    }

    private static GameBinding binding(String sourceId, Instant updatedAt) {
        GameBinding binding = new GameBinding();
        binding.setSourceId(sourceId);
        binding.setSourceType(XBOX);
        binding.setUpdatedAt(updatedAt);
        return binding;
    }

    @Test
    void movesTheMostRecentlyUpdatedLegacyBinding() {
        GameBinding older = binding("9NNSH80C4LJ7", Instant.parse("2026-11-18T00:00:00Z"));
        GameBinding newer = binding("1234", Instant.parse("2026-12-10T00:00:00Z"));
        when(bindings.findByUserAndSourceTypeAndSourceIdIn(user, XBOX, List.of("9NNSH80C4LJ7", "1234")))
            .thenReturn(List.of(older, newer));

        migration.adopt(user, XBOX, "9NP1P1WFS0LB", List.of("9NNSH80C4LJ7", "1234"));

        assertThat(newer.getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(older.getSourceId()).isEqualTo("9NNSH80C4LJ7");
        verify(bindings).save(newer);
    }

    @Test
    void keepsTheBindingAlreadyStoredUnderTheCurrentId() {
        when(bindings.findByUserAndSourceIdAndSourceType(user, "9NP1P1WFS0LB", XBOX))
            .thenReturn(Optional.of(binding("9NP1P1WFS0LB", Instant.now())));

        migration.adopt(user, XBOX, "9NP1P1WFS0LB", List.of("1234"));

        verify(bindings, never()).findByUserAndSourceTypeAndSourceIdIn(any(), any(), anyCollection());
        verify(bindings, never()).save(any());
    }

    @Test
    void movesTheGlobalMappingToo() {
        GameMapping mapping = new GameMapping();
        mapping.setSourceType(XBOX);
        mapping.setSourceId("1234");
        when(mappings.findBySourceTypeAndSourceId(XBOX, "1234")).thenReturn(Optional.of(mapping));

        migration.adopt(user, XBOX, "9NP1P1WFS0LB", List.of("9R3F7V8SQ2XD", "1234"));

        assertThat(mapping.getSourceId()).isEqualTo("9NP1P1WFS0LB");
        verify(mappings).save(mapping);
    }

    @Test
    void checksOncePerUserAndId() {
        migration.adopt(user, XBOX, "9NP1P1WFS0LB", List.of("1234"));
        migration.adopt(user, XBOX, "9NP1P1WFS0LB", List.of("1234"));

        verify(bindings, times(1)).findByUserAndSourceIdAndSourceType(user, "9NP1P1WFS0LB", XBOX);
        verify(mappings, times(1)).findBySourceTypeAndSourceId(XBOX, "9NP1P1WFS0LB");
    }

    @Test
    void nothingToDoWhenTheOnlyLegacyIdIsTheCurrentOne() {
        migration.adopt(user, XBOX, "1234", List.of("1234"));

        verify(bindings, never()).findByUserAndSourceIdAndSourceType(any(), anyString(), any());
    }

    @Test
    void aFailureIsLoggedAndRetried() {
        when(bindings.findByUserAndSourceIdAndSourceType(user, "9NP1P1WFS0LB", XBOX))
            .thenThrow(new IllegalStateException("db down")).thenReturn(Optional.empty());

        assertThatCode(() -> migration.adopt(user, XBOX, "9NP1P1WFS0LB", List.of("1234"))).doesNotThrowAnyException();
        migration.adopt(user, XBOX, "9NP1P1WFS0LB", List.of("1234"));

        verify(bindings, times(2)).findByUserAndSourceIdAndSourceType(user, "9NP1P1WFS0LB", XBOX);
    }
}
