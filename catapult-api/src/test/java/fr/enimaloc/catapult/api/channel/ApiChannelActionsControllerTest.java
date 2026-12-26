package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.steam.SteamApiKeyEntry;
import fr.enimaloc.catapult.getter.steam.SteamApiKeyRotator;
import fr.enimaloc.catapult.service.connections.ProviderConnectionsDto;
import fr.enimaloc.catapult.service.connections.SteamProfileDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The binding, settings, Steam token and account actions (see the sibling classes for the rest). */
class ApiChannelActionsControllerTest extends ApiChannelActionsTestSupport {

    @Autowired ObjectProvider<SteamApiKeyRotator> rotators;

    private UserAccount owner;
    private UserAccount moderator;
    private final UUID bindingId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        owner = registered("streamer");
        moderator = registered("mod");
        when(channelAccessService.canAccess(any(), eq(owner))).thenReturn(true);
    }

    /** {@code method} {@code path} under the channel's routes, as {@code user}, with {@code json} as its body. */
    private MockHttpServletRequestBuilder as(UserAccount user, HttpMethod method, String path, String json) {
        MockHttpServletRequestBuilder request = request(method, "/api/internal/users/" + owner.getId() + path)
                .with(userJwt(user.getId())).with(csrf());
        return json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private GameBinding storedBinding() {
        GameBinding binding = new GameBinding();
        binding.setId(bindingId);
        binding.setUser(owner);
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.setSourceName("Valheim");
        binding.setStatus(GameBinding.Status.AUTO);
        when(bindingService.findBinding(owner, bindingId)).thenReturn(Optional.of(binding));
        return binding;
    }

    @Nested
    class Bindings {
        @Test
        void cclToggle_byAModerator_isAppliedAndPublished() throws Exception {
            GameBinding binding = storedBinding();

            mvc.perform(as(moderator, HttpMethod.PUT, "/bindings/" + bindingId + "/ccl-enabled", "{\"enabled\":false}"))
                    .andExpect(status().isNoContent());

            verify(bindingService).toggleCclEnabled(owner, bindingId, false);
            verify(channelEventPublisher).bindingUpserted(owner.getId(), binding);
        }

        @Test
        void toggleCcl_publishesAfterTheWrite() throws Exception {
            GameBinding binding = storedBinding();

            mvc.perform(as(moderator, HttpMethod.PUT, "/bindings/" + bindingId + "/ccl-enabled", "{\"enabled\":false}"))
                    .andExpect(status().isNoContent());

            InOrder order = inOrder(bindingService, channelEventPublisher);
            order.verify(bindingService).toggleCclEnabled(owner, bindingId, false);
            order.verify(bindingService).findBinding(owner, bindingId);
            order.verify(channelEventPublisher).bindingUpserted(owner.getId(), binding);
        }

        @Test
        void ignoredToggle() throws Exception {
            storedBinding();

            mvc.perform(as(moderator, HttpMethod.PUT, "/bindings/" + bindingId + "/ignored", "{\"ignored\":true}"))
                    .andExpect(status().isNoContent());

            verify(bindingService).toggleIgnored(owner, bindingId, true);
            verify(channelEventPublisher).bindingUpserted(any(), any());
        }

        @Test
        void title_byAModerator_isTrimmedSavedAndPublished() throws Exception {
            GameBinding binding = storedBinding();
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);

            mvc.perform(as(moderator, HttpMethod.PUT, "/bindings/" + bindingId + "/title", "{\"title\":\" {{GAME}} speedrun \"}"))
                    .andExpect(status().isNoContent());

            verify(bindingService).setTitle(owner, bindingId, "{{GAME}} speedrun");
            verify(channelEventPublisher).bindingUpserted(owner.getId(), binding);
        }

        @Test
        void title_blankIsBackToTheChannelWideOne() throws Exception {
            storedBinding();
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/bindings/" + bindingId + "/title", "{\"title\":\"  \"}"))
                    .andExpect(status().isNoContent());

            verify(bindingService).setTitle(owner, bindingId, null);
        }

        @Test
        void title_isAFeatureGate() throws Exception {
            when(streamTitle.isAvailableFor(owner)).thenReturn(false);

            mvc.perform(as(owner, HttpMethod.PUT, "/bindings/" + bindingId + "/title", "{\"title\":\"x\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("feature_disabled"));
            verify(bindingService, never()).setTitle(any(), any(), any());
        }

        @Test
        void title_longerThanATitle_isRefused() throws Exception {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/bindings/" + bindingId + "/title",
                            "{\"title\":\"" + "x".repeat(141) + "\"}"))
                    .andExpect(status().isBadRequest());
            verify(bindingService, never()).setTitle(any(), any(), any());
        }

        @Test
        void title_withAnUnknownVariable_isATemplateProblem() throws Exception {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/bindings/" + bindingId + "/title",
                            "{\"title\":\"{{ NOPE }} live\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("template_invalid"))
                    .andExpect(jsonPath("$.problems.length()").value(1))
                    .andExpect(jsonPath("$.problems[0].code").value("UNKNOWN_VARIABLE"))
                    .andExpect(jsonPath("$.problems[0].start").value(0))
                    .andExpect(jsonPath("$.problems[0].length").value(10))
                    .andExpect(jsonPath("$.problems[0].name").value("NOPE"))
                    .andExpect(jsonPath("$.problems[0].path").doesNotExist());
            verify(bindingService, never()).setTitle(any(), any(), any());
        }

        @Test
        void title_withAConditionOutsideItsExperiment_isATemplateProblem() throws Exception {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);
            when(streamTitle.titleScope(owner)).thenReturn(
                    fr.enimaloc.catapult.common.template.TemplateCatalog.title(Set.of()));

            mvc.perform(as(owner, HttpMethod.PUT, "/bindings/" + bindingId + "/title",
                            "{\"title\":\"{{HAS_GAME ? [[a]] : [[b]]}}\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("template_invalid"))
                    .andExpect(jsonPath("$.problems[0].code").value("CONDITIONS_DISABLED"));
            verify(bindingService, never()).setTitle(any(), any(), any());
        }

        @Test
        void vanishedBinding_isNotPublished() throws Exception {
            mvc.perform(as(moderator, HttpMethod.PUT, "/bindings/" + bindingId + "/ignored", "{\"ignored\":true}"))
                    .andExpect(status().isNoContent());

            verify(channelEventPublisher, never()).bindingUpserted(any(), any());
        }

        @Test
        void update_defaultsMissingCclsToNone() throws Exception {
            storedBinding();

            mvc.perform(as(moderator, HttpMethod.PATCH, "/bindings/" + bindingId, "{\"twitchGameId\":\"7\",\"twitchGameName\":\"Doom\"}"))
                    .andExpect(status().isNoContent());

            verify(bindingService).updateBinding(owner, bindingId, "7", "Doom", Set.of(), false);
        }

        @Test
        void update_withCcls() throws Exception {
            mvc.perform(as(moderator, HttpMethod.PATCH, "/bindings/" + bindingId,
                            "{\"twitchGameId\":\"7\",\"twitchGameName\":\"Doom\",\"ccls\":[\"Gore\"]}"))
                    .andExpect(status().isNoContent());

            verify(bindingService).updateBinding(owner, bindingId, "7", "Doom", Set.of("Gore"), false);
        }

        @Test
        void delete_isPublished() throws Exception {
            mvc.perform(as(moderator, HttpMethod.DELETE, "/bindings/" + bindingId, null)).andExpect(status().isNoContent());

            verify(bindingService).deleteBinding(owner, bindingId);
            verify(channelEventPublisher).bindingDeleted(owner.getId(), bindingId);
        }

        @Test
        void steamPrivateAck_byAModerator_acknowledges() throws Exception {
            mvc.perform(as(moderator, HttpMethod.POST, "/bindings/" + bindingId + "/steam-private-ack", null))
                    .andExpect(status().isNoContent());

            verify(steamPrivateAdviceService).acknowledge(owner, bindingId);
        }

        @Test
        void steamPrivateAck_onAnInaccessibleChannel_isForbidden() throws Exception {
            when(channelAccessService.canAccess(moderator, owner)).thenReturn(false);

            mvc.perform(as(moderator, HttpMethod.POST, "/bindings/" + bindingId + "/steam-private-ack", null))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(steamPrivateAdviceService);
        }

        @Test
        void inaccessibleChannel_isForbidden() throws Exception {
            when(channelAccessService.canAccess(moderator, owner)).thenReturn(false);

            mvc.perform(as(moderator, HttpMethod.DELETE, "/bindings/" + bindingId, null)).andExpect(status().isForbidden());

            verifyNoInteractions(bindingService);
        }
    }

    @Nested
    class Settings {
        private UserSettings saved() {
            ArgumentCaptor<UserSettings> captor = ArgumentCaptor.forClass(UserSettings.class);
            verify(userSettingsRepository).save(captor.capture());
            return captor.getValue();
        }

        @Test
        void ccl_replacesTheBlockedListOfExistingSettings() throws Exception {
            UserSettings existing = new UserSettings();
            existing.setBlockedCcls(new java.util.HashSet<>(Set.of("Old")));
            when(userSettingsRepository.findById(owner.getId())).thenReturn(Optional.of(existing));

            mvc.perform(as(moderator, HttpMethod.PUT, "/settings/ccl", "{\"cclEnabled\":false,\"blockedCcls\":[\"Gore\"]}"))
                    .andExpect(status().isNoContent());

            assertThat(saved()).isSameAs(existing);
            assertThat(existing.isCclFeatureEnabled()).isFalse();
            assertThat(existing.getBlockedCcls()).containsExactly("Gore");
            verify(channelEventPublisher).settingsUpdated(owner.getId(), existing);
        }

        @Test
        void tws_createsSettingsForAChannelWithoutAny() throws Exception {
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/tws", "{\"enabled\":true,\"blockedTws\":null}"))
                    .andExpect(status().isNoContent());

            UserSettings created = saved();
            assertThat(created.getUser()).isSameAs(owner);
            assertThat(created.isTwFeatureEnabled()).isTrue();
            assertThat(created.getBlockedTws()).isEmpty();
        }

        @Test
        void noGame_appliesTheDefaultRightAwayWhenNothingIsDetected() throws Exception {
            when(streamStateService.isLive(owner)).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/no-game", """
                            {"twitchGameId":"1","twitchGameName":"Just Chatting","ccls":["Gore"],
                             "applyOnStreamStart":true,"applyOnNoGame":true,"applyOnStreamEnd":false}"""))
                    .andExpect(status().isNoContent());

            UserSettings settings = saved();
            assertThat(settings.getNoGameTwitchGameName()).isEqualTo("Just Chatting");
            assertThat(settings.getNoGameCcls()).containsExactly("Gore");
            assertThat(settings.isApplyDefaultOnStreamStart()).isTrue();
            assertThat(settings.isApplyDefaultOnNoGame()).isTrue();
            assertThat(settings.isApplyDefaultOnStreamEnd()).isFalse();
            verify(twitchService).resetToDefault(owner);
        }

        @Test
        void noGame_savesThenAppliesThenPublishes() throws Exception {
            when(streamStateService.isLive(owner)).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/no-game", """
                            {"twitchGameId":"1","twitchGameName":"Just Chatting","ccls":null,
                             "applyOnStreamStart":false,"applyOnNoGame":true,"applyOnStreamEnd":false}"""))
                    .andExpect(status().isNoContent());

            InOrder order = inOrder(userSettingsRepository, twitchService, channelEventPublisher);
            order.verify(userSettingsRepository).save(any(UserSettings.class));
            order.verify(twitchService).resetToDefault(owner);
            order.verify(channelEventPublisher).settingsUpdated(eq(owner.getId()), any(UserSettings.class));
        }

        @Test
        void noGame_applyOnNoGameOff_onlySaves() throws Exception {
            when(streamStateService.isLive(owner)).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/no-game", """
                            {"twitchGameId":"1","twitchGameName":"Just Chatting","ccls":null,
                             "applyOnStreamStart":false,"applyOnNoGame":false,"applyOnStreamEnd":false}"""))
                    .andExpect(status().isNoContent());

            assertThat(saved().isApplyDefaultOnNoGame()).isFalse();
            verify(twitchService, never()).resetToDefault(any());
        }

        @Test
        void noGame_offline_onlySaves() throws Exception {
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/no-game", """
                            {"twitchGameId":"1","twitchGameName":"Just Chatting","ccls":null,
                             "applyOnStreamStart":false,"applyOnNoGame":true,"applyOnStreamEnd":false}"""))
                    .andExpect(status().isNoContent());

            assertThat(saved().getNoGameTwitchGameId()).isEqualTo("1");
            verify(twitchService, never()).resetToDefault(any());
        }

        @Test
        void noGame_readsTheCustomBindingOnlyWhenNothingIsDetected() throws Exception {
            when(gameStateService.getLastKnownGame(owner)).thenReturn(Optional.of(
                    new fr.enimaloc.catapult.getter.DetectedGame("1", GameBinding.SourceType.STEAM, "Doom")));

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/no-game", """
                            {"twitchGameId":"1","twitchGameName":"Just Chatting","ccls":null,
                             "applyOnStreamStart":true,"applyOnNoGame":true,"applyOnStreamEnd":true}"""))
                    .andExpect(status().isNoContent());

            verify(customBindingActivations, never()).active(any());
            verify(twitchService, never()).resetToDefault(any());
        }

        @Test
        void noGame_leavesTheCategoryAloneWhileAGameIsDetected() throws Exception {
            when(gameStateService.getLastKnownGame(owner)).thenReturn(Optional.of(
                    new fr.enimaloc.catapult.getter.DetectedGame("1", GameBinding.SourceType.STEAM, "Doom")));

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/no-game", """
                            {"ccls":null,"applyOnStreamStart":false,"applyOnNoGame":false,"applyOnStreamEnd":false}"""))
                    .andExpect(status().isNoContent());

            verify(twitchService, never()).resetToDefault(any());
        }

        @Test
        void title_savesTheSwitchAndTheTemplate() throws Exception {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);

            mvc.perform(as(moderator, HttpMethod.PUT, "/settings/title", "{\"enabled\":true,\"template\":\"Playing {{GAME}}\"}"))
                    .andExpect(status().isNoContent());

            UserSettings settings = saved();
            assertThat(settings.isTitleFeatureEnabled()).isTrue();
            assertThat(settings.getTitleTemplate()).isEqualTo("Playing {{GAME}}");
            verify(channelEventPublisher).settingsUpdated(owner.getId(), settings);
        }

        @Test
        void title_isAFeatureGate() throws Exception {
            when(streamTitle.isAvailableFor(owner)).thenReturn(false);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/title", "{\"enabled\":true,\"template\":\"x\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("feature_disabled"))
                    .andExpect(jsonPath("$.detail").value("Title settings not available for this channel"));
            verify(userSettingsRepository, never()).save(any());
        }

        @Test
        void raid_savesHowRecentAGameIsPutBack() throws Exception {
            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(true);

            mvc.perform(as(moderator, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":15}"))
                    .andExpect(status().isNoContent());

            UserSettings settings = saved();
            assertThat(settings.getRaidRestoreGameMinutes()).isEqualTo(15);
            verify(channelEventPublisher).settingsUpdated(owner.getId(), settings);
        }

        @Test
        void raid_isAFeatureGate() throws Exception {
            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(false);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":15}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("feature_disabled"))
                    .andExpect(jsonPath("$.detail").value("Raid settings not available for this channel"));
            verify(userSettingsRepository, never()).save(any());
        }

        @Test
        void raid_closedGateBeatsAnInvalidDelay() throws Exception {
            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(false);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":500}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("feature_disabled"));

            verify(userSettingsRepository, never()).save(any());
        }

        @Test
        void raid_nullOrZeroTurnsItOff() throws Exception {
            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(true);
            UserSettings existing = new UserSettings();
            existing.setRaidRestoreGameMinutes(30);
            when(userSettingsRepository.findById(owner.getId())).thenReturn(Optional.of(existing));

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":0}"))
                    .andExpect(status().isNoContent());
            assertThat(existing.getRaidRestoreGameMinutes()).isNull();

            existing.setRaidRestoreGameMinutes(30);
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":null}"))
                    .andExpect(status().isNoContent());
            assertThat(existing.getRaidRestoreGameMinutes()).isNull();
        }

        @Test
        void raid_refusesADelayOutsideOneToHundredTwentyMinutes() throws Exception {
            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":121}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":-5}"))
                    .andExpect(status().isBadRequest());

            verify(userSettingsRepository, never()).save(any());
        }

        @Test
        void raid_refusedWhileTheExperimentIsOffForTheChannel() throws Exception {
            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(false);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/raid", "{\"restoreGameMinutes\":15}"))
                    .andExpect(status().isForbidden());

            verify(userSettingsRepository, never()).save(any());
        }

        @Test
        void noGame_leavesTheCategoryAloneWhileACustomBindingIsActive() throws Exception {
            fr.enimaloc.catapult.domain.binding.CustomBinding art = new fr.enimaloc.catapult.domain.binding.CustomBinding();
            art.setId(UUID.randomUUID());
            art.setName("Art");
            when(customBindingActivations.active(owner)).thenReturn(Optional.of(
                    new fr.enimaloc.catapult.domain.binding.CustomBindingActivation(owner.getId(), art,
                            java.time.Instant.now())));

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/no-game", """
                            {"twitchGameId":"1","twitchGameName":"Just Chatting","ccls":null,
                             "applyOnStreamStart":false,"applyOnNoGame":true,"applyOnStreamEnd":false}"""))
                    .andExpect(status().isNoContent());

            assertThat(saved().getNoGameTwitchGameId()).isEqualTo("1");
            verify(twitchService, never()).resetToDefault(any());
        }

        @Test
        void incompleteFallback() throws Exception {
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/incomplete-fallback",
                            "{\"twitchGameId\":\"2\",\"twitchGameName\":\"Other\",\"ccls\":[\"Drugs\"]}"))
                    .andExpect(status().isNoContent());

            UserSettings settings = saved();
            assertThat(settings.getIncompleteFallbackTwitchGameId()).isEqualTo("2");
            assertThat(settings.getIncompleteFallbackCcls()).containsExactly("Drugs");
        }
    }

    @Nested
    class SteamPersonalToken {
        private final SteamProfileDto profile = new SteamProfileDto(true, false, false, false, 15L, true, true);

        @BeforeEach
        void stubProfile() {
            when(steamProfileDiagnostics.diagnose(owner)).thenReturn(profile);
            when(tokenEncryptionService.encrypt("KEY")).thenReturn("enc");
            when(tokenEncryptionService.decrypt("enc")).thenReturn("KEY");
        }

        @Test
        void save_encryptsAndPoolsTheTrimmedToken() throws Exception {
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/steam-personal-token", "{\"token\":\"  KEY  \",\"shared\":false}"))
                    .andExpect(status().isNoContent());

            assertThat(owner.getSteamPersonalToken()).isEqualTo("enc");
            assertThat(owner.isSteamTokenShared()).isFalse();
            verify(userAccountRepository).save(owner);
            verify(steamApiKeyRepository).deleteByOwner(owner);
            verify(steamApiKeyRepository).save(argThat((SteamApiKeyEntry key) ->
                    key.getOwner() == owner && key.isExclusive()));
            verify(channelEventPublisher).steamProfileChanged(owner.getId(), profile);
        }

        @Test
        void save_keyAlreadyPooled_isntPooledTwice() throws Exception {
            when(steamApiKeyRepository.existsById("KEY")).thenReturn(true);

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/steam-personal-token", "{\"token\":\"KEY\",\"shared\":true}"))
                    .andExpect(status().isNoContent());

            verify(steamApiKeyRepository, never()).save(any());
        }

        @Test
        void save_blankToken_isIgnored() throws Exception {
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/steam-personal-token", "{\"token\":\"  \",\"shared\":true}"))
                    .andExpect(status().isNoContent());

            verify(userAccountRepository, never()).save(any());
            verifyNoInteractions(channelEventPublisher);
        }

        @Test
        void save_isOwnerOnly() throws Exception {
            mvc.perform(as(moderator, HttpMethod.PUT, "/settings/steam-personal-token", "{\"token\":\"KEY\",\"shared\":true}"))
                    .andExpect(status().isForbidden());
        }

        @Test
        void sharing_requiresAToken() throws Exception {
            mvc.perform(as(owner, HttpMethod.PUT, "/settings/steam-personal-token/sharing", "{\"shared\":true}"))
                    .andExpect(status().isNoContent());

            verify(userAccountRepository, never()).save(any());
        }

        @Test
        void sharing_repoolsTheKeyWithItsNewSharing() throws Exception {
            owner.setSteamPersonalToken("enc");

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/steam-personal-token/sharing", "{\"shared\":true}"))
                    .andExpect(status().isNoContent());

            assertThat(owner.isSteamTokenShared()).isTrue();
            verify(steamApiKeyRepository).save(argThat((SteamApiKeyEntry key) -> !key.isExclusive()));
            verify(channelEventPublisher).steamProfileChanged(owner.getId(), profile);
        }

        @Test
        void delete_forgetsTheTokenAndUnpoolsIt() throws Exception {
            owner.setSteamPersonalToken("enc");
            owner.setSteamTokenShared(true);

            mvc.perform(as(owner, HttpMethod.DELETE, "/settings/steam-personal-token", null)).andExpect(status().isNoContent());

            assertThat(owner.getSteamPersonalToken()).isNull();
            assertThat(owner.isSteamTokenShared()).isFalse();
            verify(steamApiKeyRepository).deleteByOwner(owner);
            verify(channelEventPublisher).steamProfileChanged(owner.getId(), profile);
        }

        @Test
        void save_withoutRotator_stillPoolsTheKeyAndAnswers204() throws Exception {
            assertThat(rotators.getIfAvailable()).isNull();

            mvc.perform(as(owner, HttpMethod.PUT, "/settings/steam-personal-token", "{\"token\":\"KEY\",\"shared\":true}"))
                    .andExpect(status().isNoContent())
                    .andExpect(content().string(""));

            verify(steamApiKeyRepository).save(argThat((SteamApiKeyEntry key) -> key.getOwner() == owner));
        }

        @Test
        void delete_withoutRotator_stillUnpoolsTheKeyAndAnswers204() throws Exception {
            assertThat(rotators.getIfAvailable()).isNull();
            owner.setSteamPersonalToken("enc");

            mvc.perform(as(owner, HttpMethod.DELETE, "/settings/steam-personal-token", null))
                    .andExpect(status().isNoContent())
                    .andExpect(content().string(""));

            verify(steamApiKeyRepository).deleteByOwner(owner);
        }
    }

    @Nested
    class Account {
        @Test
        void deletion_needsTheUsernameTyped_caseInsensitive() throws Exception {
            mvc.perform(as(owner, HttpMethod.POST, "/deletion", "{\"confirmUsername\":\"wrong\"}"))
                    .andExpect(status().isBadRequest());
            verify(accountService, never()).initiateAccountDeletion(any());

            mvc.perform(as(owner, HttpMethod.POST, "/deletion", "{\"confirmUsername\":\"STREAMER\"}"))
                    .andExpect(status().isNoContent());
            verify(accountService).initiateAccountDeletion(owner);
        }

        @Test
        void deletion_isOwnerOnly() throws Exception {
            mvc.perform(as(moderator, HttpMethod.POST, "/deletion", "{\"confirmUsername\":\"streamer\"}"))
                    .andExpect(status().isForbidden());
        }

        @Test
        void cancelDeletion() throws Exception {
            mvc.perform(as(owner, HttpMethod.DELETE, "/deletion", null)).andExpect(status().isNoContent());

            verify(accountService).cancelAccountDeletion(owner);
        }

        @Test
        void disconnect_providerIsCaseInsensitive_andPublished() throws Exception {
            mvc.perform(as(owner, HttpMethod.DELETE, "/oauth-tokens/xbox", null)).andExpect(status().isNoContent());

            verify(accountService).disconnectProvider(owner, OAuthToken.Provider.XBOX);
            verify(channelEventPublisher).connectionChanged(owner.getId(), new ProviderConnectionsDto("XBOX", false, null));
        }
    }
}
