package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.repository.webhook.WebhookDeliveryRepository;
import fr.enimaloc.catapult.site.SiteRole;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** Deletes the finished webhook deliveries older than {@link #KEPT}, every night. */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebhookPurgeJob {

    static final Duration KEPT = Duration.ofDays(7);

    private final WebhookDeliveryRepository deliveries;
    private final SiteRole siteRole;

    @Scheduled(cron = "0 30 3 * * *")
    public void purge() {
        if (!siteRole.isActive()) {
            return;
        }
        int deleted = deliveries.deleteFinishedBefore(Instant.now().minus(KEPT));
        log.info("Purged {} finished webhook deliveries", deleted);
    }
}
