package fr.enimaloc.catapult.common.dto.channel;

import java.util.List;
import java.util.Set;

public record UserSettingsDto(
        boolean cclFeatureEnabled,
        Set<String> blockedCcls,
        String noGameTwitchGameId,
        String noGameTwitchGameName,
        Set<String> noGameCcls,
        boolean applyDefaultOnStreamStart,
        boolean applyDefaultOnNoGame,
        boolean applyDefaultOnStreamEnd,
        String incompleteFallbackTwitchGameId,
        String incompleteFallbackTwitchGameName,
        Set<String> incompleteFallbackCcls,
        List<CclDto> availableCcls,
        boolean twFeatureEnabled,
        Set<String> blockedTws,
        List<TwDto> availableTws,
        // On an outgoing raid, how recent (minutes) a game is put back as the category; null: off
        Integer raidRestoreGameMinutes,
        // Whether the channel is offered that setting at all (experiment raid.restore-game)
        boolean raidRestoreGameAvailable,
        // The Twitch extension layouts of the two fallbacks (empty: they change nothing)
        List<ExtensionSlotDto> noGameExtensions,
        List<ExtensionSlotDto> incompleteFallbackExtensions,
        // Off: Catapult never touches the stream title. Boxed, like titleAvailable, so a catapult-api that predates
        // them still reads (null: off, not offered) instead of failing as a missing primitive
        Boolean titleFeatureEnabled,
        // The channel-wide title ({{GAME}}: the category's name, {{TITLE}}: the title before); null: none
        String titleTemplate,
        // Whether the channel is offered the title setting at all (experiment stream.title)
        Boolean titleAvailable,
        // The titles sent with the two fallbacks' categories; null: the channel-wide one
        String noGameTitle,
        String incompleteFallbackTitle,
        // Whether the title fields get their preview (experiment stream.title.preview); null: not offered
        Boolean titlePreviewAvailable,
        // Whether the titles read their conditions (experiment stream.title.conditions); null: not offered
        Boolean titleConditionsAvailable,
        // Whether the titles get the drops ({{DROP_NAME}}, {{DROP_END}}, DROP_ENABLED): the conditions and the
        // experiment drops; null: not offered
        Boolean titleDropsAvailable,
        // The Guest Star guests in the titles (experiment stream.title.guest_stars): null not offered, NEEDS_CONSENT
        // (the Guest Star authorization is still to give) or READY
        String titleGuestStars,
        // The experiments the event messages (Twitchat, Discord) are written under, as catapult-api checks and fills
        // them (drops, stream.title.guest_stars), independent of the title's; null: none told
        Set<String> templateEventExperiments
) {
    /** Settings without the event messages' experiments. */
    public UserSettingsDto(boolean cclFeatureEnabled, Set<String> blockedCcls, String noGameTwitchGameId,
                           String noGameTwitchGameName, Set<String> noGameCcls, boolean applyDefaultOnStreamStart,
                           boolean applyDefaultOnNoGame, boolean applyDefaultOnStreamEnd,
                           String incompleteFallbackTwitchGameId, String incompleteFallbackTwitchGameName,
                           Set<String> incompleteFallbackCcls, List<CclDto> availableCcls, boolean twFeatureEnabled,
                           Set<String> blockedTws, List<TwDto> availableTws, Integer raidRestoreGameMinutes,
                           boolean raidRestoreGameAvailable, List<ExtensionSlotDto> noGameExtensions,
                           List<ExtensionSlotDto> incompleteFallbackExtensions, Boolean titleFeatureEnabled,
                           String titleTemplate, Boolean titleAvailable, String noGameTitle,
                           String incompleteFallbackTitle, Boolean titlePreviewAvailable,
                           Boolean titleConditionsAvailable, Boolean titleDropsAvailable, String titleGuestStars) {
        this(cclFeatureEnabled, blockedCcls, noGameTwitchGameId, noGameTwitchGameName, noGameCcls,
                applyDefaultOnStreamStart, applyDefaultOnNoGame, applyDefaultOnStreamEnd,
                incompleteFallbackTwitchGameId, incompleteFallbackTwitchGameName, incompleteFallbackCcls,
                availableCcls, twFeatureEnabled, blockedTws, availableTws, raidRestoreGameMinutes,
                raidRestoreGameAvailable, noGameExtensions, incompleteFallbackExtensions, titleFeatureEnabled,
                titleTemplate, titleAvailable, noGameTitle, incompleteFallbackTitle, titlePreviewAvailable,
                titleConditionsAvailable, titleDropsAvailable, titleGuestStars, null);
    }

    /** Settings without the Guest Star guests. */
    public UserSettingsDto(boolean cclFeatureEnabled, Set<String> blockedCcls, String noGameTwitchGameId,
                           String noGameTwitchGameName, Set<String> noGameCcls, boolean applyDefaultOnStreamStart,
                           boolean applyDefaultOnNoGame, boolean applyDefaultOnStreamEnd,
                           String incompleteFallbackTwitchGameId, String incompleteFallbackTwitchGameName,
                           Set<String> incompleteFallbackCcls, List<CclDto> availableCcls, boolean twFeatureEnabled,
                           Set<String> blockedTws, List<TwDto> availableTws, Integer raidRestoreGameMinutes,
                           boolean raidRestoreGameAvailable, List<ExtensionSlotDto> noGameExtensions,
                           List<ExtensionSlotDto> incompleteFallbackExtensions, Boolean titleFeatureEnabled,
                           String titleTemplate, Boolean titleAvailable, String noGameTitle,
                           String incompleteFallbackTitle, Boolean titlePreviewAvailable,
                           Boolean titleConditionsAvailable, Boolean titleDropsAvailable) {
        this(cclFeatureEnabled, blockedCcls, noGameTwitchGameId, noGameTwitchGameName, noGameCcls,
                applyDefaultOnStreamStart, applyDefaultOnNoGame, applyDefaultOnStreamEnd,
                incompleteFallbackTwitchGameId, incompleteFallbackTwitchGameName, incompleteFallbackCcls,
                availableCcls, twFeatureEnabled, blockedTws, availableTws, raidRestoreGameMinutes,
                raidRestoreGameAvailable, noGameExtensions, incompleteFallbackExtensions, titleFeatureEnabled,
                titleTemplate, titleAvailable, noGameTitle, incompleteFallbackTitle, titlePreviewAvailable,
                titleConditionsAvailable, titleDropsAvailable, null);
    }

    /** Settings without the title's conditions nor drops. */
    public UserSettingsDto(boolean cclFeatureEnabled, Set<String> blockedCcls, String noGameTwitchGameId,
                           String noGameTwitchGameName, Set<String> noGameCcls, boolean applyDefaultOnStreamStart,
                           boolean applyDefaultOnNoGame, boolean applyDefaultOnStreamEnd,
                           String incompleteFallbackTwitchGameId, String incompleteFallbackTwitchGameName,
                           Set<String> incompleteFallbackCcls, List<CclDto> availableCcls, boolean twFeatureEnabled,
                           Set<String> blockedTws, List<TwDto> availableTws, Integer raidRestoreGameMinutes,
                           boolean raidRestoreGameAvailable, List<ExtensionSlotDto> noGameExtensions,
                           List<ExtensionSlotDto> incompleteFallbackExtensions, Boolean titleFeatureEnabled,
                           String titleTemplate, Boolean titleAvailable, String noGameTitle,
                           String incompleteFallbackTitle, Boolean titlePreviewAvailable) {
        this(cclFeatureEnabled, blockedCcls, noGameTwitchGameId, noGameTwitchGameName, noGameCcls,
                applyDefaultOnStreamStart, applyDefaultOnNoGame, applyDefaultOnStreamEnd,
                incompleteFallbackTwitchGameId, incompleteFallbackTwitchGameName, incompleteFallbackCcls,
                availableCcls, twFeatureEnabled, blockedTws, availableTws, raidRestoreGameMinutes,
                raidRestoreGameAvailable, noGameExtensions, incompleteFallbackExtensions, titleFeatureEnabled,
                titleTemplate, titleAvailable, noGameTitle, incompleteFallbackTitle, titlePreviewAvailable, null, null);
    }

    /** Settings without the title's preview. */
    public UserSettingsDto(boolean cclFeatureEnabled, Set<String> blockedCcls, String noGameTwitchGameId,
                           String noGameTwitchGameName, Set<String> noGameCcls, boolean applyDefaultOnStreamStart,
                           boolean applyDefaultOnNoGame, boolean applyDefaultOnStreamEnd,
                           String incompleteFallbackTwitchGameId, String incompleteFallbackTwitchGameName,
                           Set<String> incompleteFallbackCcls, List<CclDto> availableCcls, boolean twFeatureEnabled,
                           Set<String> blockedTws, List<TwDto> availableTws, Integer raidRestoreGameMinutes,
                           boolean raidRestoreGameAvailable, List<ExtensionSlotDto> noGameExtensions,
                           List<ExtensionSlotDto> incompleteFallbackExtensions, Boolean titleFeatureEnabled,
                           String titleTemplate, Boolean titleAvailable, String noGameTitle,
                           String incompleteFallbackTitle) {
        this(cclFeatureEnabled, blockedCcls, noGameTwitchGameId, noGameTwitchGameName, noGameCcls,
                applyDefaultOnStreamStart, applyDefaultOnNoGame, applyDefaultOnStreamEnd,
                incompleteFallbackTwitchGameId, incompleteFallbackTwitchGameName, incompleteFallbackCcls,
                availableCcls, twFeatureEnabled, blockedTws, availableTws, raidRestoreGameMinutes,
                raidRestoreGameAvailable, noGameExtensions, incompleteFallbackExtensions, titleFeatureEnabled,
                titleTemplate, titleAvailable, noGameTitle, incompleteFallbackTitle, null, null, null);
    }

    /** Settings without the fallbacks' own titles. */
    public UserSettingsDto(boolean cclFeatureEnabled, Set<String> blockedCcls, String noGameTwitchGameId,
                           String noGameTwitchGameName, Set<String> noGameCcls, boolean applyDefaultOnStreamStart,
                           boolean applyDefaultOnNoGame, boolean applyDefaultOnStreamEnd,
                           String incompleteFallbackTwitchGameId, String incompleteFallbackTwitchGameName,
                           Set<String> incompleteFallbackCcls, List<CclDto> availableCcls, boolean twFeatureEnabled,
                           Set<String> blockedTws, List<TwDto> availableTws, Integer raidRestoreGameMinutes,
                           boolean raidRestoreGameAvailable, List<ExtensionSlotDto> noGameExtensions,
                           List<ExtensionSlotDto> incompleteFallbackExtensions, Boolean titleFeatureEnabled,
                           String titleTemplate, Boolean titleAvailable) {
        this(cclFeatureEnabled, blockedCcls, noGameTwitchGameId, noGameTwitchGameName, noGameCcls,
                applyDefaultOnStreamStart, applyDefaultOnNoGame, applyDefaultOnStreamEnd,
                incompleteFallbackTwitchGameId, incompleteFallbackTwitchGameName, incompleteFallbackCcls,
                availableCcls, twFeatureEnabled, blockedTws, availableTws, raidRestoreGameMinutes,
                raidRestoreGameAvailable, noGameExtensions, incompleteFallbackExtensions, titleFeatureEnabled,
                titleTemplate, titleAvailable, null, null, null, null, null);
    }

    /** Settings without the stream title (off, and not offered). */
    public UserSettingsDto(boolean cclFeatureEnabled, Set<String> blockedCcls, String noGameTwitchGameId,
                           String noGameTwitchGameName, Set<String> noGameCcls, boolean applyDefaultOnStreamStart,
                           boolean applyDefaultOnNoGame, boolean applyDefaultOnStreamEnd,
                           String incompleteFallbackTwitchGameId, String incompleteFallbackTwitchGameName,
                           Set<String> incompleteFallbackCcls, List<CclDto> availableCcls, boolean twFeatureEnabled,
                           Set<String> blockedTws, List<TwDto> availableTws, Integer raidRestoreGameMinutes,
                           boolean raidRestoreGameAvailable, List<ExtensionSlotDto> noGameExtensions,
                           List<ExtensionSlotDto> incompleteFallbackExtensions) {
        this(cclFeatureEnabled, blockedCcls, noGameTwitchGameId, noGameTwitchGameName, noGameCcls,
                applyDefaultOnStreamStart, applyDefaultOnNoGame, applyDefaultOnStreamEnd,
                incompleteFallbackTwitchGameId, incompleteFallbackTwitchGameName, incompleteFallbackCcls,
                availableCcls, twFeatureEnabled, blockedTws, availableTws, raidRestoreGameMinutes,
                raidRestoreGameAvailable, noGameExtensions, incompleteFallbackExtensions, false, null, false, null, null);
    }

    /** Settings without extension layouts nor the stream title. */
    public UserSettingsDto(boolean cclFeatureEnabled, Set<String> blockedCcls, String noGameTwitchGameId,
                           String noGameTwitchGameName, Set<String> noGameCcls, boolean applyDefaultOnStreamStart,
                           boolean applyDefaultOnNoGame, boolean applyDefaultOnStreamEnd,
                           String incompleteFallbackTwitchGameId, String incompleteFallbackTwitchGameName,
                           Set<String> incompleteFallbackCcls, List<CclDto> availableCcls, boolean twFeatureEnabled,
                           Set<String> blockedTws, List<TwDto> availableTws, Integer raidRestoreGameMinutes,
                           boolean raidRestoreGameAvailable) {
        this(cclFeatureEnabled, blockedCcls, noGameTwitchGameId, noGameTwitchGameName, noGameCcls,
                applyDefaultOnStreamStart, applyDefaultOnNoGame, applyDefaultOnStreamEnd,
                incompleteFallbackTwitchGameId, incompleteFallbackTwitchGameName, incompleteFallbackCcls,
                availableCcls, twFeatureEnabled, blockedTws, availableTws, raidRestoreGameMinutes,
                raidRestoreGameAvailable, List.of(), List.of());
    }
}
