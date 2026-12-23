package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.common.dto.notification.Severity;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.service.notification.NotificationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * Sends a streamer the advice to make a game private on Steam, in its own transaction: a refused or failed
 * notification never rolls back the detection or the admin's mapping save that asked for it.
 */
@Component
public class SteamPrivateNotifier {

    private final NotificationService notifications;
    /** catapult-web's public address: NotificationService only takes an absolute call to action. */
    private final String webUrl;

    public SteamPrivateNotifier(NotificationService notifications,
                                @Value("${app.web-url:http://localhost:8080}") String webUrl) {
        this.notifications = notifications;
        this.webUrl = webUrl.endsWith("/") ? webUrl.substring(0, webUrl.length() - 1) : webUrl;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void send(GameBinding binding) {
        UserAccount owner = binding.getUser();
        String login = owner.getTwitchUsername() == null ? "" : owner.getTwitchUsername().toLowerCase(Locale.ROOT);
        notifications.create(new NotificationService.CreateRequest("Jeu à passer en privé sur Steam",
                "Steam signale « " + binding.getSourceName() + " » comme jeu en cours, ce qui peut fausser la "
                        + "détection de Catapult. Dans ta bibliothèque Steam, fais un clic droit sur le jeu → Gérer → "
                        + "Marquer comme privé, puis clique « C'est fait » sur ton tableau de bord.",
                Severity.WARNING, webUrl + "/channel/" + login, "Voir mon tableau de bord", null, owner.getId()), owner);
    }
}
