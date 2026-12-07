package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.EventLineDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.domain.gameevents.EventDestination;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.domain.gameevents.EventScope;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.notification.TwitchatEventActionService;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The cards' and the defaults' lines, over the entities (H2); the live lines of CS2 and Dota 2 in particular. */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:panelTest;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=KEY,VALUE",
        "logging.level.org.hibernate.tool.schema=ERROR"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({GameEventRoutesPanel.class, GameEventRouteService.class, GameEventRoutesPanelTest.Config.class})
class GameEventRoutesPanelTest {

    @TestConfiguration
    static class Config {
        @Bean
        GameEventSources sources(GameMappingRepository mappings) {
            return new GameEventSources(List.of(), mock(IgdbService.class), mappings);
        }
    }

    @Autowired GameEventRoutesPanel panel;
    @Autowired GameEventRouteService routes;
    @Autowired TestEntityManager em;
    @MockitoBean GameMappingRepository mappings;
    @MockitoBean TwitchatWidgetSettingsService twitchat;
    @MockitoBean TwitchatEventActionService twitchatActions;

    private UserAccount user;

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setTwitchUsername("streamer1");
        em.persist(user);
    }

    private GameBinding steam(String appId, String name) {
        GameBinding binding = new GameBinding();
        binding.setUser(user);
        binding.setSourceId(appId);
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.setSourceName(name);
        binding.setStatus(GameBinding.Status.AUTO);
        return em.persist(binding);
    }

    private static EventLineDto line(EventRoutesStateDto state, EventLineKind kind) {
        return state.lines().stream().filter(l -> l.kind().equals(kind.name())).findFirst().orElseThrow();
    }

    private static List<String> liveKinds(EventRoutesStateDto state) {
        return state.lines().stream().filter(l -> "live".equals(l.group())).map(EventLineDto::kind).toList();
    }

    @Test
    void cs2CardShowsLiveLinesEvenWithAnAdminOverride() {
        GameBinding cs2 = steam("730", "Counter-Strike 2");
        GameMapping mapping = new GameMapping();
        mapping.setEventProvidersOverridden(true);
        mapping.setEventProviders(Set.of("faceit"));
        when(mappings.findBySourceTypeAndSourceId(eq(GameBinding.SourceType.STEAM), eq("730")))
                .thenReturn(Optional.of(mapping));

        EventRoutesStateDto state = panel.card(user, cs2.getId());

        assertThat(liveKinds(state)).containsExactlyInAnyOrderElementsOf(
                GsiGame.CS2.lines().stream().map(Enum::name).toList());
        assertThat(line(state, EventLineKind.MATCH_ENDED).available()).isTrue();
        assertThat(line(state, EventLineKind.MATCH_ENDED).group()).isNull();
        assertThat(state.lines().stream().filter(l -> "live".equals(l.group())).allMatch(EventLineDto::available))
                .isTrue();
    }

    @Test
    void dota2CardShowsMatchEndedAndLiveLines() {
        GameBinding dota = steam("570", "Dota 2");
        when(mappings.findBySourceTypeAndSourceId(any(), any())).thenReturn(Optional.empty());

        EventRoutesStateDto state = panel.card(user, dota.getId());

        assertThat(line(state, EventLineKind.MATCH_ENDED).available()).isTrue();
        assertThat(liveKinds(state)).hasSize(13);
        assertThat(state.gsiGame()).isEqualTo("dota2");
    }

    @Test
    void otherCardHasNoLiveLine() {
        GameBinding tf2 = steam("440", "Team Fortress 2");
        when(mappings.findBySourceTypeAndSourceId(any(), any())).thenReturn(Optional.empty());
        assertThat(panel.card(user, tf2.getId()).gsiGame()).isNull();

        EventRoutesStateDto state = panel.card(user, tf2.getId());

        assertThat(liveKinds(state)).isEmpty();
        assertThat(line(state, EventLineKind.MATCH_ENDED).available()).isFalse();
    }

    @Test
    void defaultsListEveryLiveKind() {
        EventRoutesStateDto state = panel.defaults(user);

        List<String> live = state.lines().stream()
                .filter(l -> l.scope().equals(EventScope.ALL_GAMES.name()) && "live".equals(l.group()))
                .map(EventLineDto::kind).toList();
        List<String> expected = java.util.Arrays.stream(EventLineKind.values()).filter(EventLineKind::live)
                .map(Enum::name).toList();
        assertThat(expected).hasSize(22);
        assertThat(live).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(state.lines().stream().filter(l -> l.scope().equals(EventScope.INCOMPLETE.name())
                && "live".equals(l.group()))).hasSize(22);
    }

    @Test
    void setOnCardAcceptsALiveLine() {
        GameBinding cs2 = steam("730", "Counter-Strike 2");
        when(mappings.findBySourceTypeAndSourceId(any(), any())).thenReturn(Optional.empty());

        EventRoutesStateDto state = panel.setOnCard(user, cs2.getId(), new EventRouteRequest("BINDING",
                "KILL_SCORED", null, "TWITCHAT", null, true));

        assertThat(line(state, EventLineKind.KILL_SCORED).customized()).isTrue();
        em.flush();
        em.clear();
        assertThat(routes.resolve(user, em.find(GameBinding.class, cs2.getId()), null, false,
                EventLineKind.KILL_SCORED)).isEqualTo(new Targets(Set.of(), true));
    }
}
