package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.FetchBudget;
import fr.enimaloc.catapult.service.enrichment.UpstreamBudgetExceededException;
import fr.enimaloc.catapult.service.enrichment.rastats.RetroAchievementsStatsService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.PlatformStats;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Status;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamFresh;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamStatsService;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamStatsUnavailableException;
import fr.enimaloc.catapult.service.enrichment.xboxstats.XboxStatsService;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CoreReadersTest {

    private final SteamStatsService steam = mock(SteamStatsService.class);
    private final XboxStatsService xbox = mock(XboxStatsService.class);
    private final RetroAchievementsStatsService ra = mock(RetroAchievementsStatsService.class);
    private final IgdbService igdb = mock(IgdbService.class);
    private final PollerShare share = mock(PollerShare.class);
    private UserAccount user;

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setSteamId("7656");
        when(share.tryAcquire(any())).thenReturn(true);
    }

    private static Achievement achievement(String id, boolean unlocked, Integer points) {
        return new Achievement(id, "n" + id, "d" + id, "icon", unlocked, unlocked ? Instant.EPOCH : null, null, points,
                false);
    }

    private static Snapshot ok(ReadResult result) {
        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        return ((ReadResult.Ok) result).snapshot();
    }

    // --- Steam ---

    @Test
    void steamResolvesTheDetectedAppElseIgdbsMapping() {
        SteamReader reader = new SteamReader(steam, igdb, share);
        when(igdb.findExternalUid("1905", GameBinding.SourceType.STEAM)).thenReturn(Optional.of("730"));

        assertThat(reader.resolve(user, new DetectedGame("440", GameBinding.SourceType.STEAM, "TF2"), null))
                .contains(new Resolved(ProviderKey.STEAM, "440"));
        // An admin chose Steam for a game detected elsewhere: its Steam app is IGDB's
        assertThat(reader.resolve(user, new DetectedGame("x", GameBinding.SourceType.XBOX, "CS"), "1905"))
                .contains(new Resolved(ProviderKey.STEAM, "730"));
        user.setSteamId(null);
        assertThat(reader.resolve(user, new DetectedGame("440", GameBinding.SourceType.STEAM, "TF2"), null)).isEmpty();
    }

    @Test
    void raChosenForAGameDetectedElsewhere_takesTheGamePlayedNow() {
        RetroAchievementsReader reader = new RetroAchievementsReader(ra, share);
        DetectedGame retroArch = new DetectedGame("1118310", GameBinding.SourceType.STEAM, "RetroArch");
        when(ra.resolveGame(eq(user), any(), eq("RetroArch"), any())).thenAnswer(inv ->
                inv.<DetectedGame>getArgument(1).getSourceType() == GameBinding.SourceType.MANUAL
                        ? Optional.of(1446) : Optional.empty());

        assertThat(reader.resolve(user, retroArch, null)).contains(new Resolved(ProviderKey.RETROACHIEVEMENTS, "1446"));
    }

    @Test
    void eachPlatformCoversOnlyTheGamesDetectedOnIt() {
        SteamReader steamReader = new SteamReader(steam, igdb, share);
        XboxReader xboxReader = new XboxReader(xbox, igdb);
        RetroAchievementsReader raReader = new RetroAchievementsReader(ra, share);
        DetectedGame onSteam = new DetectedGame("730", GameBinding.SourceType.STEAM, "Counter-Strike 2");
        DetectedGame onXbox = new DetectedGame("1234", GameBinding.SourceType.XBOX, "Halo Infinite");
        DetectedGame manual = new DetectedGame("m", GameBinding.SourceType.MANUAL, "Super Mario World");
        DetectedGame onBattleNet = new DetectedGame("WoW", GameBinding.SourceType.BATTLENET, "WoW");

        assertThat(steamReader.covers(onSteam, "1905")).isTrue();
        assertThat(steamReader.covers(onXbox, "1905")).isFalse();
        assertThat(steamReader.covers(onBattleNet, "123")).isFalse();
        assertThat(xboxReader.covers(onXbox, null)).isTrue();
        assertThat(xboxReader.covers(onSteam, "1905")).isFalse();
        assertThat(raReader.covers(manual, null)).isTrue();
        assertThat(raReader.covers(onSteam, null)).isFalse();
        assertThat(raReader.covers(onXbox, null)).isFalse();
    }

    @Test
    void steamUnlockedOnlyAndRuleStats() {
        SteamReader reader = new SteamReader(steam, igdb, share);
        when(steam.fresh(eq(user), eq("730"), any(), eq(Set.of("total_kills")), any())).thenReturn(Optional.of(
                new SteamFresh(List.of(achievement("A", true, null)), Map.of("total_kills", new BigDecimal("42")),
                        Map.of("total_kills", "Kills"))));

        Snapshot snapshot = ok(reader.read(user, new Resolved(ProviderKey.STEAM, "730"), Set.of("total_kills"), false));

        assertThat(snapshot.unlocked()).containsOnlyKeys("A");
        assertThat(snapshot.stats().get("total_kills").name()).isEqualTo("Kills");
        assertThat(snapshot.stats().get("total_kills").number()).isEqualByComparingTo("42");
        assertThat(snapshot.stats().get("total_kills").display()).isEqualTo("42");
        // The game's achievements unlocked, a stat of every Steam game
        assertThat(snapshot.stats().get("achievements").number()).isEqualByComparingTo("1");
        assertThat(snapshot.stats().get("achievements").name()).isEqualTo("Succès débloqués");
    }

    @Test
    void steamPoolShareRefusedSkips() {
        SteamReader reader = new SteamReader(steam, igdb, share);
        when(share.tryAcquire(PollerShare.Pool.STEAM_POOL)).thenReturn(false);
        when(steam.fresh(any(), anyString(), any(), any(), any())).thenAnswer(inv -> {
            FetchBudget pooled = inv.getArgument(4);
            if (!pooled.tryAcquire()) {
                throw new UpstreamBudgetExceededException(Duration.ofSeconds(5));
            }
            return Optional.empty();
        });

        assertThat(reader.read(user, new Resolved(ProviderKey.STEAM, "730"), Set.of(), false))
                .isInstanceOf(ReadResult.Skipped.class);
    }

    @Test
    void steamOutageOrPrivateSkips() {
        SteamReader reader = new SteamReader(steam, igdb, share);
        when(steam.fresh(any(), anyString(), any(), any(), any())).thenThrow(new SteamStatsUnavailableException("x"));
        assertThat(reader.read(user, new Resolved(ProviderKey.STEAM, "730"), Set.of(), false))
                .isInstanceOf(ReadResult.Skipped.class);
    }

    // --- Xbox ---

    @Test
    void xboxGamerscoreIsTheSumOfUnlockedPoints() {
        XboxReader reader = new XboxReader(xbox, igdb);
        when(xbox.freshAchievements(eq(user), eq("123"), any())).thenReturn(Optional.of(List.of(
                achievement("1", true, 10), achievement("2", true, 25), achievement("3", false, 50))));

        Snapshot snapshot = ok(reader.read(user, new Resolved(ProviderKey.XBOX, "123"), Set.of(), false));

        assertThat(snapshot.unlocked()).containsOnlyKeys("1", "2");
        assertThat(snapshot.stats().get("gamerscore").number()).isEqualByComparingTo("35");
    }

    @Test
    void xboxResolvesThroughTheTitleHistory() {
        XboxReader reader = new XboxReader(xbox, igdb);
        DetectedGame halo = new DetectedGame("42", GameBinding.SourceType.XBOX, "Halo");
        when(xbox.resolveTitle(eq(user), eq(halo), eq(Optional.empty()), eq("Halo"), any(), eq(FetchBudget.UNLIMITED)))
                .thenReturn(Optional.of("42"));

        assertThat(reader.resolve(user, halo, null)).contains(new Resolved(ProviderKey.XBOX, "42"));
    }

    // --- RetroAchievements ---

    @Test
    void raPointsAndHardcore() {
        RetroAchievementsReader reader = new RetroAchievementsReader(ra, share);
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("points", 15);
        extra.put("hardcorePoints", 5);
        when(ra.freshGame(eq(user), eq(228), any())).thenReturn(Optional.of(new PlatformStats(Status.OK, "228", null,
                null, null, null, List.of(achievement("1", true, 5), achievement("2", false, 10)), extra)));

        Snapshot snapshot = ok(reader.read(user, new Resolved(ProviderKey.RETROACHIEVEMENTS, "228"), Set.of(), false));

        assertThat(snapshot.unlocked()).containsOnlyKeys("1");
        assertThat(snapshot.stats().get("points").number()).isEqualByComparingTo("15");
        assertThat(snapshot.stats().get("hardcorePoints").number()).isEqualByComparingTo("5");
    }

    @Test
    void raShareRefusedSkips() {
        RetroAchievementsReader reader = new RetroAchievementsReader(ra, share);
        when(share.tryAcquire(PollerShare.Pool.RETROACHIEVEMENTS)).thenReturn(false);
        when(ra.freshGame(any(), eq(228), any())).thenAnswer(inv -> {
            FetchBudget pooled = inv.getArgument(2);
            if (!pooled.tryAcquire()) {
                throw new UpstreamBudgetExceededException(Duration.ofSeconds(5));
            }
            return Optional.empty();
        });

        assertThat(reader.read(user, new Resolved(ProviderKey.RETROACHIEVEMENTS, "228"), Set.of(), false))
                .isInstanceOf(ReadResult.Skipped.class);
    }
}
