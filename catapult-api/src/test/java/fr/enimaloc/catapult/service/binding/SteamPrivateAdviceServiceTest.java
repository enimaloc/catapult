package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.common.dto.notification.Severity;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.notification.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SteamPrivateAdviceServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-23T20:00:00Z");

    @Mock SteamPrivateAdviceLookup lookup;
    @Mock GameBindingRepository bindings;
    @Mock NotificationService notifications;

    private SteamPrivateAdviceService service;
    private UserAccount owner;

    @BeforeEach
    void setUp() {
        service = new SteamPrivateAdviceService(lookup, bindings, notifications, Clock.fixed(NOW, ZoneOffset.UTC));
        owner = new UserAccount();
        owner.setId(UUID.randomUUID());
        owner.setTwitchUsername("Streamer");
    }

    private GameBinding binding(GameBinding.SourceType type, String sourceId) {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setUser(owner);
        binding.setSourceType(type);
        binding.setSourceId(sourceId);
        binding.setSourceName("Wallpaper Engine");
        binding.setStatus(GameBinding.Status.AUTO);
        return binding;
    }

    private GameBinding advised() {
        GameBinding binding = binding(GameBinding.SourceType.STEAM, "431960");
        lenient().when(lookup.advised(binding)).thenReturn(true);
        return binding;
    }

    @Test
    void onDetected_firstTime_notifiesAndStampsNotifiedAt() {
        GameBinding binding = advised();

        service.onDetected(binding);

        verify(notifications).create(argThat(r -> r.severity() == Severity.WARNING
                && r.title().equals("Jeu à passer en privé sur Steam")
                && r.body().contains("« Wallpaper Engine »") && r.body().contains("Marquer comme privé")
                && r.ctaUrl().equals("/channel/streamer") && r.ctaLabel().equals("Voir mon tableau de bord")
                && owner.getId().equals(r.targetUserId())), eq(owner));
        assertThat(binding.getSteamPrivateNotifiedAt()).isEqualTo(NOW);
        verify(bindings).save(binding);
    }

    @Test
    void onDetected_alreadyNotified_notAcknowledged_doesNothing() {
        GameBinding binding = advised();
        binding.setSteamPrivateNotifiedAt(NOW.minus(Duration.ofDays(2)));

        service.onDetected(binding);

        verifyNoInteractions(notifications);
        verify(bindings, never()).save(any());
    }

    @Test
    void onDetected_acknowledgedWithinGrace_doesNothing() {
        GameBinding binding = advised();
        binding.setSteamPrivateNotifiedAt(NOW.minus(Duration.ofDays(2)));
        binding.setSteamPrivateAcknowledgedAt(NOW.minus(Duration.ofMinutes(9)));

        service.onDetected(binding);

        verifyNoInteractions(notifications);
        assertThat(binding.getSteamPrivateAcknowledgedAt()).isNotNull();
    }

    @Test
    void onDetected_acknowledgedPastGrace_rearmsAndNotifies() {
        GameBinding binding = advised();
        binding.setSteamPrivateNotifiedAt(NOW.minus(Duration.ofDays(2)));
        binding.setSteamPrivateAcknowledgedAt(NOW.minus(Duration.ofMinutes(11)));

        service.onDetected(binding);

        verify(notifications, times(1)).create(any(), eq(owner));
        assertThat(binding.getSteamPrivateAcknowledgedAt()).isNull();
        assertThat(binding.getSteamPrivateNotifiedAt()).isEqualTo(NOW);
        verify(bindings).save(binding);
    }

    @Test
    void onDetected_notAdvised_doesNothing() {
        GameBinding binding = binding(GameBinding.SourceType.STEAM, "730");
        when(lookup.advised(binding)).thenReturn(false);

        service.onDetected(binding);

        verifyNoInteractions(notifications);
        verify(bindings, never()).save(any());
    }

    @Test
    void onDetected_unsavedBinding_doesNothing() {
        GameBinding binding = advised();
        binding.setId(null);

        service.onDetected(binding);

        verifyNoInteractions(notifications);
    }

    @Test
    void onDetected_manualOrIgnoredBinding_stillAdvised() {
        GameBinding binding = advised();
        binding.setStatus(GameBinding.Status.MANUAL);
        binding.setIgnored(true);

        service.onDetected(binding);

        verify(notifications).create(any(), eq(owner));
    }

    @Test
    void onDetected_notificationFails_doesNotThrow() {
        GameBinding binding = advised();
        when(notifications.create(any(), any())).thenThrow(new IllegalStateException("redis down"));

        service.onDetected(binding);

        // Not told: told again at the next detection
        assertThat(binding.getSteamPrivateNotifiedAt()).isNull();
    }

    @Test
    void notifyExisting_skipsAlreadyNotifiedAndAcknowledged() {
        GameBinding fresh = advised();
        GameBinding notified = binding(GameBinding.SourceType.STEAM, "431960");
        notified.setSteamPrivateNotifiedAt(NOW.minus(Duration.ofDays(1)));
        GameBinding acknowledged = binding(GameBinding.SourceType.STEAM, "431960");
        acknowledged.setSteamPrivateAcknowledgedAt(NOW.minus(Duration.ofDays(1)));
        when(bindings.findAllBySourceTypeAndSourceId(GameBinding.SourceType.STEAM, "431960"))
                .thenReturn(List.of(fresh, notified, acknowledged));

        int told = service.notifyExisting("431960");

        assertThat(told).isEqualTo(1);
        verify(notifications, times(1)).create(any(), eq(owner));
        assertThat(fresh.getSteamPrivateNotifiedAt()).isEqualTo(NOW);
    }

    @Test
    void acknowledge_otherChannelBinding_returnsFalse() {
        UUID id = UUID.randomUUID();
        when(bindings.findByIdAndUser(id, owner)).thenReturn(Optional.empty());

        assertThat(service.acknowledge(owner, id)).isFalse();
        verify(bindings, never()).save(any());
    }

    @Test
    void acknowledge_notAdvised_returnsFalse() {
        GameBinding binding = binding(GameBinding.SourceType.STEAM, "730");
        when(bindings.findByIdAndUser(binding.getId(), owner)).thenReturn(Optional.of(binding));
        when(lookup.advised(binding)).thenReturn(false);

        assertThat(service.acknowledge(owner, binding.getId())).isFalse();
        assertThat(binding.getSteamPrivateAcknowledgedAt()).isNull();
    }

    @Test
    void acknowledge_ownAdvised_stampsNow() {
        GameBinding binding = advised();
        when(bindings.findByIdAndUser(binding.getId(), owner)).thenReturn(Optional.of(binding));

        assertThat(service.acknowledge(owner, binding.getId())).isTrue();
        assertThat(binding.getSteamPrivateAcknowledgedAt()).isEqualTo(NOW);
        verify(bindings).save(binding);
    }
}
