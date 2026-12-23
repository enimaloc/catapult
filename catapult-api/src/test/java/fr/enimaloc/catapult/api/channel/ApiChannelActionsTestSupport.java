package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.service.dryrun.DryRunHeldDecisions;
import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.repository.steam.SteamApiKeyRepository;
import fr.enimaloc.catapult.security.Authz;
import fr.enimaloc.catapult.security.MethodSecurityConfig;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.account.AccountService;
import fr.enimaloc.catapult.service.account.ChannelAccountActions;
import fr.enimaloc.catapult.service.account.ChannelSettingsService;
import fr.enimaloc.catapult.service.binding.ChannelDashboardActions;
import fr.enimaloc.catapult.service.steam.SteamPersonalTokenService;
import fr.enimaloc.catapult.service.steam.SteamPersonalTokenStore;
import fr.enimaloc.catapult.service.account.BotToggleService;
import fr.enimaloc.catapult.service.account.ChannelAccessService;
import fr.enimaloc.catapult.service.binding.BindingService;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.RaidRestoreGateService;
import fr.enimaloc.catapult.service.binding.RaidRestoreHold;
import fr.enimaloc.catapult.service.binding.SchedulerService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.template.StreamTemplateStates;
import fr.enimaloc.catapult.service.category.CategoryApplier;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.service.connections.SteamProfileDiagnostics;
import fr.enimaloc.catapult.service.notification.ChannelEventPublisher;
import fr.enimaloc.catapult.service.notification.TwitchatEventDispatcher;
import fr.enimaloc.catapult.service.notification.TwitchatEventActionService;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import fr.enimaloc.catapult.service.twitch.TwitchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import org.junit.jupiter.api.BeforeEach;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/** Shared slice for the ApiChannelActionsController tests: every collaborator mocked. */
@WebMvcTest(
        controllers = ApiChannelActionsController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiUserResolver.class, MethodSecurityConfig.class, Authz.class, CategoryChain.class, CategoryApplier.class,
        DryRunHeldDecisions.class,
        ChannelSettingsService.class, ChannelDashboardActions.class, SteamPersonalTokenService.class,
        SteamPersonalTokenStore.class, ChannelAccountActions.class,
        RaidRestoreHold.class})
abstract class ApiChannelActionsTestSupport {

    @Autowired MockMvc mvc;

    @MockitoBean UserAccountRepository userAccountRepository;
    @MockitoBean UserSettingsRepository userSettingsRepository;
    @MockitoBean ChannelAccessService channelAccessService;
    @MockitoBean BindingService bindingService;
    @MockitoBean fr.enimaloc.catapult.service.binding.SteamPrivateAdviceService steamPrivateAdviceService;
    @MockitoBean BotToggleService botToggleService;
    @MockitoBean TwitchService twitchService;
    @MockitoBean GameStateService gameStateService;
    @MockitoBean StreamStateService streamStateService;
    @MockitoBean StreamTemplateStates streamTemplateStates;
    @MockitoBean AccountService accountService;
    @MockitoBean TokenEncryptionService tokenEncryptionService;
    @MockitoBean SteamApiKeyRepository steamApiKeyRepository;
    @MockitoBean ChannelEventPublisher channelEventPublisher;
    @MockitoBean SchedulerService schedulerService;
    @MockitoBean TwitchatWidgetSettingsService twitchatWidgetSettingsService;
    @MockitoBean TwitchatEventActionService twitchatEventActionService;
    @MockitoBean TwitchatEventDispatcher twitchatEventDispatcher;
    @MockitoBean SteamProfileDiagnostics steamProfileDiagnostics;
    @MockitoBean RaidRestoreGateService raidRestoreGate;
    @MockitoBean fr.enimaloc.catapult.service.title.StreamTitleService streamTitle;
    @MockitoBean ExtensionLayoutApplier extensionLayoutApplier;
    @MockitoBean fr.enimaloc.catapult.service.binding.GameBindingLookup gameBindingLookup;
    @MockitoBean fr.enimaloc.catapult.service.binding.CustomBindingActivations customBindingActivations;
    @MockitoBean fr.enimaloc.catapult.service.emergency.EmergencyViews emergencyViews;
    @MockitoBean fr.enimaloc.catapult.service.emergency.EmergencyStopService emergencyStopService;
    @MockitoBean fr.enimaloc.catapult.service.speedrun.SpeedrunAccountService speedrunAccountService;
    @MockitoBean fr.enimaloc.catapult.service.retroachievements.RetroAchievementsAccountService retroAchievementsAccountService;
    @MockitoBean fr.enimaloc.catapult.service.blizzard.BlizzardAccountService blizzardAccountService;
    @MockitoBean fr.enimaloc.catapult.service.bungie.BungieLinkService bungieLinkService;
    @MockitoBean fr.enimaloc.catapult.service.riot.RiotAccountService riotAccountService;
    @MockitoBean fr.enimaloc.catapult.service.faceit.FaceitAccountService faceitAccountService;
    @MockitoBean fr.enimaloc.catapult.service.chess.ChessAccountService chessAccountService;
    @MockitoBean fr.enimaloc.catapult.service.osu.OsuLinkService osuLinkService;
    @MockitoBean fr.enimaloc.catapult.service.hypixel.HypixelAccountService hypixelAccountService;
    @MockitoBean fr.enimaloc.catapult.service.supercell.SupercellAccountService supercellAccountService;

    /** Every title read in the title's whole language, as a member with every experiment open. */
    @BeforeEach
    void titleScope() {
        when(streamTitle.titleScope(any())).thenReturn(TemplateCatalog.TITLE);
    }

    static RequestPostProcessor userJwt(UUID id) {
        return jwt().jwt(j -> j.subject(id.toString()).claim("twitchId", "123"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    /** A known account, found by its id and its username. */
    UserAccount registered(String username) {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setTwitchUsername(username);
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(userAccountRepository.findByTwitchUsername(username)).thenReturn(Optional.of(user));
        return user;
    }
}
