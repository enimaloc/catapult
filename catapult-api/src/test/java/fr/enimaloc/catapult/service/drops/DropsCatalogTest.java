package fr.enimaloc.catapult.service.drops;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DropsCatalogTest {

    private static final Instant NOW = Instant.parse("2026-11-12T12:00:00Z");
    private final TtvDropsClient client = mock(TtvDropsClient.class);
    private final MutableClock clock = new MutableClock(NOW);
    private final DropsCatalog catalog = new DropsCatalog(client, clock, true, Duration.ofHours(2));

    private static DropCampaign campaign(String id, String gameId, Instant end, boolean restricted, String... allowed) {
        return new DropCampaign(id, "Campaign " + id, gameId, "Game", NOW.minusSeconds(3600), end,
                "https://example.test/" + id, null, restricted, Set.of(allowed));
    }

    private void listed(DropCampaign... campaigns) {
        when(client.activeCampaigns()).thenReturn(List.of(campaigns));
        catalog.refresh();
    }

    @Test
    void openCampaign_runsForAnyChannel() {
        listed(campaign("a", "1", NOW.plusSeconds(60), false));

        assertThat(catalog.runningFor("42", "1")).extracting(DropCampaign::id).containsExactly("a");
        assertThat(catalog.runningFor("42", "2")).isEmpty();
    }

    @Test
    void restricted_onlyForAllowedChannels() {
        listed(campaign("a", "1", NOW.plusSeconds(60), true, "42"));

        assertThat(catalog.runningFor("42", "1")).hasSize(1);
        assertThat(catalog.runningFor("43", "1")).isEmpty();
    }

    @Test
    void nullChannelId_neverForRestricted() {
        listed(campaign("a", "1", NOW.plusSeconds(60), true, "42"), campaign("b", "1", NOW.plusSeconds(60), false));

        assertThat(catalog.runningFor(null, "1")).extracting(DropCampaign::id).containsExactly("b");
    }

    @Test
    void outsideItsDates_notRunning() {
        listed(campaign("a", "1", NOW.minusSeconds(1), false));

        assertThat(catalog.runningFor("42", "1")).isEmpty();
    }

    @Test
    void failedRefresh_keepsThePreviousList() {
        listed(campaign("a", "1", NOW.plusSeconds(3600), false));
        when(client.activeCampaigns()).thenThrow(new IllegalStateException("ttvdrops down"));

        catalog.refresh();

        assertThat(catalog.runningFor("42", "1")).hasSize(1);
    }

    @Test
    void olderThanTwoHours_isEmpty() {
        listed(campaign("a", "1", NOW.plus(Duration.ofDays(5)), false));
        clock.now = NOW.plus(Duration.ofHours(2)).plusSeconds(1);

        assertThat(catalog.runningFor("42", "1")).isEmpty();
    }

    @Test
    void firstEnding_picksTheEarliestEnd() {
        listed(campaign("late", "1", NOW.plusSeconds(7200), false), campaign("soon", "1", NOW.plusSeconds(60), false),
                campaign("other", "2", NOW.plusSeconds(60), false));

        assertThat(catalog.runningFor("42", "1")).extracting(DropCampaign::id).containsExactly("soon", "late");
        assertThat(catalog.firstEndingFor("42", new ArrayList<>(List.of("1", "2", "3"))))
                .containsOnlyKeys("1", "2")
                .hasEntrySatisfying("1", c -> assertThat(c.id()).isEqualTo("soon"));
    }

    @Test
    void runningCategoryIds_forTheChannel() {
        listed(campaign("a", "1", NOW.plusSeconds(60), false), campaign("b", "2", NOW.plusSeconds(60), true, "43"),
                campaign("c", "3", NOW.minusSeconds(1), false));

        assertThat(catalog.runningCategoryIds("42")).containsExactly("1");
    }

    @Test
    void refreshOff_neverCallsTtvdrops() {
        DropsCatalog off = new DropsCatalog(client, clock, false, Duration.ofHours(2));
        when(client.activeCampaigns()).thenThrow(new AssertionError("called"));

        off.refresh();

        assertThat(off.runningFor("42", "1")).isEmpty();
    }

    @Test
    void refreshNow_success_returnsCount() {
        when(client.activeCampaigns()).thenReturn(List.of(campaign("a", "1", NOW.plusSeconds(60), false),
                campaign("b", "2", NOW.plusSeconds(60), false)));

        assertThat(catalog.refreshNow()).isEqualTo(new DropsCatalog.RefreshOutcome.Refreshed(2, NOW));
        assertThat(catalog.adminView().fetchedAt()).isEqualTo(NOW);
        assertThat(catalog.adminView().lastError()).isNull();
    }

    @Test
    void refreshNow_failure_keepsListAndRecordsError() {
        listed(campaign("a", "1", NOW.plusSeconds(3600), false));
        when(client.activeCampaigns()).thenThrow(new IllegalStateException("boom"));

        DropsCatalog.RefreshOutcome outcome = catalog.refreshNow();

        assertThat(outcome).isInstanceOfSatisfying(DropsCatalog.RefreshOutcome.Failed.class,
                f -> assertThat(f.message()).contains("boom"));
        assertThat(catalog.adminView().campaigns()).hasSize(1);
        assertThat(catalog.adminView().lastError()).contains("boom");
        assertThat(catalog.adminView().lastErrorAt()).isEqualTo(NOW);
        assertThat(catalog.runningFor("42", "1")).hasSize(1);
    }

    @Test
    void refreshNow_successAfterFailure_clearsError() {
        when(client.activeCampaigns()).thenThrow(new IllegalStateException("boom"))
                .thenReturn(List.of(campaign("a", "1", NOW.plusSeconds(60), false)));

        catalog.refreshNow();
        catalog.refreshNow();

        assertThat(catalog.adminView().lastError()).isNull();
        assertThat(catalog.adminView().lastErrorAt()).isNull();
    }

    @Test
    void refreshNow_ignoresDisabledFlag() {
        DropsCatalog off = new DropsCatalog(client, clock, false, Duration.ofHours(2));
        when(client.activeCampaigns()).thenReturn(List.of(campaign("a", "1", NOW.plusSeconds(60), false)));

        off.refresh();
        verify(client, never()).activeCampaigns();

        assertThat(off.refreshNow()).isInstanceOf(DropsCatalog.RefreshOutcome.Refreshed.class);
        assertThat(off.runningFor("42", "1")).hasSize(1);
    }

    @Test
    void refreshNow_whileRunning_busy() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(client.activeCampaigns()).thenAnswer(inv -> {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return List.of();
        });
        Thread first = new Thread(catalog::refreshNow);
        first.start();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(catalog.refreshNow()).isInstanceOf(DropsCatalog.RefreshOutcome.Busy.class);

        release.countDown();
        first.join(5000);
        verify(client, times(1)).activeCampaigns();
    }

    @Test
    void adminView_stale_stillLists() {
        listed(campaign("a", "1", NOW.plus(Duration.ofDays(5)), false));
        clock.now = NOW.plus(Duration.ofHours(3));

        DropsCatalog.AdminView view = catalog.adminView();

        assertThat(view.stale()).isTrue();
        assertThat(view.campaigns()).hasSize(1);
        assertThat(catalog.runningFor("42", "1")).isEmpty();
    }

    @Test
    void adminView_freshIsNotStale_sortedByEnd() {
        listed(campaign("late", "1", NOW.plusSeconds(7200), false), campaign("soon", "2", NOW.plusSeconds(60), false));

        DropsCatalog.AdminView view = catalog.adminView();

        assertThat(view.stale()).isFalse();
        assertThat(view.campaigns()).extracting(DropCampaign::id).containsExactly("soon", "late");
    }

    @Test
    void adminView_neverRead() {
        DropsCatalog.AdminView view = catalog.adminView();

        assertThat(view.fetchedAt()).isNull();
        assertThat(view.stale()).isTrue();
        assertThat(view.campaigns()).isEmpty();
    }

    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
