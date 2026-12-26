package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.service.dryrun.DryRunHeldDecisions;
import fr.enimaloc.catapult.chat.command.registry.catapult.CatapultSetGameFunction;
import fr.enimaloc.catapult.event.listener.GameEventListener;
import fr.enimaloc.catapult.service.account.BotToggleService;
import fr.enimaloc.catapult.service.binding.schedule.CustomBindingScheduler;
import fr.enimaloc.catapult.repository.template.StreamTemplateStateRepository;
import fr.enimaloc.catapult.service.category.CategoryApplier;
import fr.enimaloc.catapult.service.template.StreamTemplateStates;
import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.notification.TwitchatActionExecutor;
import fr.enimaloc.catapult.service.notification.TwitchatActionTokenService;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.repository.binding.CustomBindingActivationRepository;
import fr.enimaloc.catapult.repository.binding.CustomBindingRepository;
import fr.enimaloc.catapult.repository.binding.CustomBindingScheduleRefusalRepository;
import fr.enimaloc.catapult.repository.binding.CustomBindingScheduleRepository;
import fr.enimaloc.catapult.site.SiteRole;
import org.springframework.context.ApplicationEventPublisher;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.service.igdb.IgdbGameDetailsService;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.notification.ChannelEventPublisher;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.repository.title.StreamTitleStateRepository;
import fr.enimaloc.catapult.service.drops.DropsCatalog;
import fr.enimaloc.catapult.service.drops.DropsGate;
import fr.enimaloc.catapult.service.gueststar.GuestStarConsent;
import fr.enimaloc.catapult.service.gueststar.GuestStarRoster;
import fr.enimaloc.catapult.service.title.StreamTitleService;
import fr.enimaloc.catapult.service.notification.TwitchatEventDispatcher;
import fr.enimaloc.catapult.service.tw.TwResolverService;
import fr.enimaloc.catapult.service.twitch.TwitchService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Mockito tests build each bean by hand and never see a Spring dependency cycle: this one wires the real custom
 * binding beans and the detection path ({@link GameEventListener}, {@link BindingService}) together, with circular
 * references forbidden, so a dependency added on either side that closes a loop fails here.
 */
class CustomBindingWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withAllowCircularReferences(false)
            // IgdbService is @DependsOn("flyway"): a stand-in is enough here
            .withBean("flyway", Object.class, Object::new)
            .withBean(CustomBindingActivations.class)
            .withBean(CustomBindingService.class)
            .withBean(CustomBindingUserLocks.class)
            .withBean(CustomBindingScheduler.class)
            .withBean(CustomBindingScheduleRepository.class, () -> mock(CustomBindingScheduleRepository.class))
            .withBean(SiteRole.class, () -> mock(SiteRole.class))
            .withBean(GameEventListener.class)
            .withBean(BindingService.class)
            .withBean(SteamPrivateAdviceService.class)
            .withBean(SteamPrivateAdviceLookup.class)
            .withBean(SteamPrivateNotifier.class, () -> mock(SteamPrivateNotifier.class))
            .withBean(GameBindingLookup.class)
            .withBean(GameStateService.class)
            .withBean(StreamStateService.class)
            .withBean(RaidRestoreGameService.class)
            .withBean(RaidRestoreHold.class)
            .withBean(CategoryChain.class)
            .withBean(DryRunHeldDecisions.class)
            .withBean(CategoryApplier.class)
            .withBean(StreamTemplateStates.class)
            .withBean(StreamTemplateStateRepository.class, () -> mock(StreamTemplateStateRepository.class))
            .withBean(ExtensionLayoutApplier.class, () -> mock(ExtensionLayoutApplier.class))
            .withBean(RaidRestoreGateService.class, () -> mock(RaidRestoreGateService.class))
            .withBean(GameMappingRepository.class, () -> mock(GameMappingRepository.class))
            .withBean(CustomBindingRepository.class, () -> mock(CustomBindingRepository.class))
            .withBean(CustomBindingActivationRepository.class, () -> mock(CustomBindingActivationRepository.class))
            .withBean(CustomBindingScheduleRefusalRepository.class,
                    () -> mock(CustomBindingScheduleRefusalRepository.class))
            .withBean(ApplicationEventPublisher.class, () -> mock(ApplicationEventPublisher.class))
            .withBean(GameBindingRepository.class, () -> mock(GameBindingRepository.class))
            .withBean(UserSettingsRepository.class, () -> mock(UserSettingsRepository.class))
            .withBean(UserAccountRepository.class, () -> mock(UserAccountRepository.class))
            .withBean(OAuthTokenRepository.class, () -> mock(OAuthTokenRepository.class))
            .withBean(TwitchService.class, () -> mock(TwitchService.class))
            .withBean(ExperimentService.class, () -> mock(ExperimentService.class))
            .withBean(PremiumService.class, () -> mock(PremiumService.class))
            // The titles' checks: the real service, its own leaves mocked
            .withBean(StreamTitleService.class)
            .withBean(DropsGate.class)
            .withBean(StreamTitleStateRepository.class, () -> mock(StreamTitleStateRepository.class))
            .withBean(DropsCatalog.class, () -> mock(DropsCatalog.class))
            .withBean(GuestStarRoster.class, () -> mock(GuestStarRoster.class))
            .withBean(GuestStarConsent.class, () -> mock(GuestStarConsent.class))
            .withBean(ChannelEventPublisher.class, () -> mock(ChannelEventPublisher.class))
            .withBean(TwitchatEventDispatcher.class, () -> mock(TwitchatEventDispatcher.class))
            .withBean(fr.enimaloc.catapult.event.outbound.OutboundEventPublisher.class,
                    () -> mock(fr.enimaloc.catapult.event.outbound.OutboundEventPublisher.class))
            .withBean(IgdbService.class, () -> mock(IgdbService.class))
            .withBean(IgdbGameDetailsService.class, () -> mock(IgdbGameDetailsService.class))
            .withBean(TwResolverService.class, () -> mock(TwResolverService.class))
            // The manual category changes that end an activation
            .withBean(CatapultSetGameFunction.class)
            .withBean(TwitchatActionExecutor.class)
            .withBean(TwitchatActionTokenService.class, () -> mock(TwitchatActionTokenService.class))
            .withBean(BotToggleService.class, () -> mock(BotToggleService.class));

    @Test
    void theCustomBindingBeansAndTheDetectionPath_wireWithoutACycle() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(CustomBindingService.class);
            assertThat(context).hasSingleBean(CustomBindingActivations.class);
            assertThat(context).hasSingleBean(GameEventListener.class);
            assertThat(context).hasSingleBean(CustomBindingScheduler.class);
            assertThat(context).hasSingleBean(CatapultSetGameFunction.class);
            assertThat(context).hasSingleBean(TwitchatActionExecutor.class);
        });
    }

    @Test
    void theRunnerDoesCatchACycle() {
        // Control: the same runner fails on a real constructor cycle, so the test above proves something
        new ApplicationContextRunner()
                .withAllowCircularReferences(false)
                .withBean(CycleA.class)
                .withBean(CycleB.class)
                .run(context -> assertThat(context).hasFailed());
    }

    static class CycleA {
        CycleA(CycleB b) {}
    }

    static class CycleB {
        CycleB(CycleA a) {}
    }
}
