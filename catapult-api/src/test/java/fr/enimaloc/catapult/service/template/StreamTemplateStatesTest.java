package fr.enimaloc.catapult.service.template;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.template.StreamTemplateState;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.repository.template.StreamTemplateStateRepository;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.category.CategoryChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StreamTemplateStatesTest {

    @Mock StreamTemplateStateRepository repository;
    @Mock UserSettingsRepository settingsRepository;
    @Mock StreamStateService streamStateService;

    StreamTemplateStates states;
    UserAccount user;
    UserSettings settings;
    AtomicLong clock = new AtomicLong();

    @BeforeEach
    void setUp() {
        states = new StreamTemplateStates(repository, settingsRepository, streamStateService);
        states.nanos = clock::get;
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        when(streamStateService.isLive(user)).thenReturn(true);
        settings = new UserSettings();
        when(settingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
    }

    private GameBinding binding() {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setSourceName("steam");
        binding.setGameName("Factorio");
        binding.setTwitchGameId("33214");
        binding.setTwitchGameName("Factorio (Twitch)");
        return binding;
    }

    private void applied(GameBinding binding, boolean mature, boolean custom, boolean incomplete, boolean tw,
                         boolean noGame, String game) {
        states.recordCategoryApplied(user, binding);
        verify(repository).upsertCategoryApplied(org.mockito.ArgumentMatchers.eq(user.getId()),
                org.mockito.ArgumentMatchers.eq(game), org.mockito.ArgumentMatchers.eq(binding.getTwitchGameId()),
                org.mockito.ArgumentMatchers.eq(binding.getTwitchGameName()),
                org.mockito.ArgumentMatchers.eq(mature), org.mockito.ArgumentMatchers.eq(custom),
                org.mockito.ArgumentMatchers.eq(incomplete), org.mockito.ArgumentMatchers.eq(tw),
                org.mockito.ArgumentMatchers.eq(noGame), any());
    }

    @Test
    void notLive_writesNothing() {
        when(streamStateService.isLive(user)).thenReturn(false);

        states.recordChannelUpdate(user, "t", "1", "c", false);
        states.recordCategoryApplied(user, binding());

        verifyNoInteractions(repository);
    }

    @Test
    void seedGoLive_writesBeforeTheStreamIsMarkedLive() {
        when(streamStateService.isLive(user)).thenReturn(false);

        states.seedGoLive(user, "Going live", "33214", "Factorio", true);

        verify(repository).upsertChannelUpdate(org.mockito.ArgumentMatchers.eq(user.getId()),
                org.mockito.ArgumentMatchers.eq("Going live"), org.mockito.ArgumentMatchers.eq("33214"),
                org.mockito.ArgumentMatchers.eq("Factorio"), org.mockito.ArgumentMatchers.eq(true), any());
    }

    @Test
    void seedGoLive_failureIsOnlyLogged() {
        org.mockito.Mockito.doThrow(new IllegalStateException("db")).when(repository)
                .upsertChannelUpdate(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());

        states.seedGoLive(user, "t", "1", "c", false);
    }

    @Test
    void aFailedCategoryWrite_isOnlyLogged_soABindingApplyIsNeverRolledBack() {
        org.mockito.Mockito.doThrow(new IllegalStateException("db")).when(repository).upsertCategoryApplied(any(),
                any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean(), any());

        states.recordCategoryApplied(user, binding());
    }

    @Test
    void channelUpdate_isOneAtomicUpsert() {
        states.recordChannelUpdate(user, "Chat", "509658", "Just Chatting", true);

        verify(repository).upsertChannelUpdate(org.mockito.ArgumentMatchers.eq(user.getId()),
                org.mockito.ArgumentMatchers.eq("Chat"), org.mockito.ArgumentMatchers.eq("509658"),
                org.mockito.ArgumentMatchers.eq("Just Chatting"), org.mockito.ArgumentMatchers.eq(true), any());
        verify(repository, never()).save(any());
        verify(repository, never()).findById(any());
    }

    @Test
    void categoryApplied_isOneAtomicUpsert_withTheBindingFlags() {
        GameBinding binding = binding();
        binding.setSourceName("custom:night");
        binding.setGameName(null);

        applied(binding, false, true, false, false, false, "custom:night");
        verify(repository, never()).save(any());
    }

    @Test
    void categoryApplied_incompleteAndNoGameSources() {
        GameBinding incomplete = binding();
        incomplete.setSourceName(CategoryChain.INCOMPLETE_FALLBACK_SOURCE);
        applied(incomplete, false, false, true, false, false, "Factorio");
    }

    @Test
    void categoryApplied_noGameFallback() {
        GameBinding noGame = binding();
        noGame.setSourceName(CategoryChain.NO_GAME_FALLBACK_SOURCE);
        applied(noGame, false, false, false, false, true, "Factorio");
    }

    @Test
    void mature_needsTheGlobalSwitchTheBindingAndAnUnblockedLabel() {
        GameBinding binding = binding();
        binding.setCclEnabled(true);
        binding.setCcls(Set.of("MatureGame", "Gambling"));
        applied(binding, true, false, false, false, false, "Factorio");
    }

    @Test
    void mature_false_whenEveryLabelIsBlockedForAPersistedBinding() {
        GameBinding binding = binding();
        binding.setCclEnabled(true);
        binding.setCcls(Set.of("Gambling"));
        applied(binding, false, false, false, false, false, "Factorio");
    }

    @Test
    void mature_blocklistIgnoredForASyntheticBinding() {
        GameBinding binding = binding();
        binding.setId(null);
        binding.setCclEnabled(true);
        binding.setCcls(Set.of("Gambling"));
        applied(binding, true, false, false, false, false, "Factorio");
    }

    @Test
    void mature_false_whenTheGlobalSwitchIsOff() {
        settings.setCclFeatureEnabled(false);
        GameBinding binding = binding();
        binding.setCclEnabled(true);
        binding.setCcls(Set.of("MatureGame"));
        applied(binding, false, false, false, false, false, "Factorio");
    }

    @Test
    void tw_needsTheFeatureTheBindingAndATw() {
        GameBinding binding = binding();
        binding.setTwEnabled(true);
        binding.setTws(Set.of("tw1"));
        applied(binding, false, false, false, true, false, "Factorio");
    }

    @Test
    void clear_deletesTheRow_evenWhenItFails() {
        org.mockito.Mockito.doThrow(new IllegalStateException("db")).when(repository).deleteById(user.getId());

        states.clear(user);

        verify(repository).deleteById(user.getId());
    }

    @Test
    void aFailedWrite_isOnlyLogged() {
        org.mockito.Mockito.doThrow(new IllegalStateException("db")).when(repository)
                .upsertChannelUpdate(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());

        states.recordChannelUpdate(user, "t", "1", "c", false);
    }

    @Test
    void expiredReads_arePurgedSoTheMapCannotGrowForever() {
        when(repository.findById(any())).thenReturn(Optional.of(new StreamTemplateState()));
        for (int i = 0; i < 300; i++) states.find(UUID.randomUUID());
        clock.addAndGet(2_000_000_000L);

        states.find(UUID.randomUUID());

        Map<?, ?> reads = (Map<?, ?>) ReflectionTestUtils.getField(states, "reads");
        assertThat(reads).hasSize(1);
    }
}
