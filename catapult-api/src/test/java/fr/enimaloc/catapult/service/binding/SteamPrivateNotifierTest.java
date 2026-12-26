package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.common.dto.notification.Severity;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.service.notification.NotificationRenderer;
import fr.enimaloc.catapult.service.notification.NotificationService;
import org.hibernate.annotations.DynamicUpdate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SteamPrivateNotifierTest {

    private final NotificationService notifications = mock(NotificationService.class);
    private final SteamPrivateNotifier notifier = new SteamPrivateNotifier(notifications, "https://catapult.example/");

    private static GameBinding binding(UserAccount owner) {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setUser(owner);
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.setSourceId("431960");
        binding.setSourceName("Wallpaper Engine");
        return binding;
    }

    @Test
    void send_aWarningWhoseCallToActionIsAnAbsoluteUrlNotificationServiceAccepts() {
        UserAccount owner = new UserAccount();
        owner.setId(UUID.randomUUID());
        owner.setTwitchUsername("Streamer");

        notifier.send(binding(owner));

        ArgumentCaptor<NotificationService.CreateRequest> sent = ArgumentCaptor.captor();
        verify(notifications).create(sent.capture(), eq(owner));
        NotificationService.CreateRequest request = sent.getValue();
        // NotificationService refuses (400) a relative call to action: the request must pass its check
        assertThat(NotificationRenderer.isValidCtaUrl(request.ctaUrl())).isTrue();
        assertThat(request.ctaUrl()).isEqualTo("https://catapult.example/channel/streamer");
        assertThat(request.severity()).isEqualTo(Severity.WARNING);
        assertThat(request.title()).isEqualTo("Jeu à passer en privé sur Steam");
        assertThat(request.body()).contains("« Wallpaper Engine »", "Marquer comme privé");
        assertThat(request.targetUserId()).isEqualTo(owner.getId());
    }

    @Test
    void send_runsInItsOwnTransaction_soAFailureNeverRollsBackTheDetectionOrTheMappingSave() throws Exception {
        Transactional tx = SteamPrivateNotifier.class.getMethod("send", GameBinding.class)
                .getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
    }

    @Test
    void gameBinding_updatesOnlyItsChangedColumns_soAStaleCopyKeepsTheAdviceDates() {
        // A long refresh holding an old copy must not write back an acknowledgement or notification it never saw
        assertThat(GameBinding.class.getAnnotation(DynamicUpdate.class)).isNotNull();
    }
}
