package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.premium.PremiumOfferDto;
import fr.enimaloc.catapult.common.dto.premium.PremiumStatusDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelListResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.controller.twitchat.TwitchatEventForms;
import fr.enimaloc.catapult.dto.index.FeatureDto;
import fr.enimaloc.catapult.dto.index.PlatformDto;
import fr.enimaloc.catapult.dto.index.SpaPage;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.MemberTemplateScopes;
import fr.enimaloc.catapult.service.debug.DebugMembers;
import fr.enimaloc.catapult.service.dryrun.DryRunMembers;
import fr.enimaloc.catapult.service.degraded.DegradedLabels;
import fr.enimaloc.catapult.service.degraded.DegradedState;
import fr.enimaloc.catapult.service.degraded.DegradedView;
import fr.enimaloc.catapult.service.emergency.EmergencyState;
import fr.enimaloc.catapult.service.http.ApiClient;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Fills the model every page template needs, shared by the full-page and fragment routes. */
@Component
@RequiredArgsConstructor
public class ModelFiller {
    /** The statuses with their own title and description (error.{code}.*); the others get error.generic.*. */
    static final Set<Integer> DESCRIBED_ERRORS = Set.of(400, 401, 403, 404, 405, 429, 500, 502, 503);
    private static final java.util.regex.Pattern INVITE_CODE = java.util.regex.Pattern.compile("[A-Z2-9]{1,12}");
    private static final String DEFAULT_PRIVACY_LANGUAGE = "en";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * What index.html's head tells search engines and link previews: the page's title, and for
     * a public page its description and absolute canonical URL (null without a current request).
     */
    public record Seo(String title, String description, String canonicalUrl, boolean indexed) {}

    /** Page-independent data every template can read as ${app.*}: the platforms add the launched gated ones. */
    public record AppModel(List<FeatureDto> features, List<PlatformDto> platforms, List<SpaPage> spa) {}

    private final Optional<BuildProperties> buildProperties;
    private final MessageSource messageSource;
    private final ApiService apiService;
    private final TwitchatEventForms twitchatEventForms;
    private final ObjectProvider<SiteMetaTags> siteMetaTags;
    private final ObjectProvider<SiteSocialLinks> siteSocialLinks;
    private final ObjectProvider<DegradedState> degradedState;
    private final ObjectProvider<DegradedLabels> degradedLabels;
    private final ObjectProvider<LaunchedPlatforms> launchedPlatforms;
    private final ObjectProvider<EmergencyState> emergencyState;
    private final ObjectProvider<DebugMembers> debugMembers;
    private final ObjectProvider<DryRunMembers> dryRunMembers;

    public void defaultAttr(Model model, String page) {
        LaunchedPlatforms launched = launchedPlatforms.getIfAvailable();
        model.addAttribute("app", new AppModel(SiteCatalog.FEATURES,
                SiteCatalog.platforms(launched == null ? List.of() : launched.ids()), SiteCatalog.PAGES));
        model.addAttribute("page", page == null ? "" : page);
    }

    /**
     * Full-page variant: also the head's {@link Seo} and admin-configured meta tags, the localized
     * titles spa.js swaps in on client-side navigation, the degraded banner's {@link DegradedView} and
     * {@link DegradedLabels}, the navbar's login and admin states (its channels come after, see
     * {@link #navChannels(Model)}), and whether the page records its OBS and Twitchat exchanges for the member's debug
     * journal (debugCapture), and whether the member is in dry run (the shell's banner, dryRun).
     */
    public void defaultAttr(Model model, String page, Locale locale) {
        defaultAttr(model, page);
        model.addAttribute("titles", titles(locale));
        model.addAttribute("seo", seo(model, page == null ? "" : page, locale));
        SiteMetaTags metaTags = siteMetaTags.getIfAvailable();
        model.addAttribute("metaTags", metaTags == null ? List.of() : metaTags.tags());
        SiteSocialLinks socialLinks = siteSocialLinks.getIfAvailable();
        model.addAttribute("socialLinks", socialLinks == null ? SiteSocialLinks.FALLBACK : socialLinks.links());
        DegradedView degraded = degradedView();
        DegradedLabels labels = degradedLabels.getIfAvailable();
        Map<String, String> effectLabels = labels == null ? Map.of() : labels.labels(locale);
        model.addAttribute("degraded", degraded);
        model.addAttribute("degradedLabels", effectLabels);
        // For degraded.js, in data-* attributes: Thymeleaf forbids static calls there, and escapes the JSON
        model.addAttribute("degradedJson", JSON.writeValueAsString(degraded));
        model.addAttribute("degradedLabelsJson", JSON.writeValueAsString(effectLabels));
        EmergencyState emergency = emergencyState.getIfAvailable();
        model.addAttribute("emergency", emergency == null ? List.of() : emergency.globalStops());
        model.addAttribute("loggedIn", ApiClient.hasSession());
        model.addAttribute("admin", isAdmin());
        String impersonated = impersonatedLogin();
        model.addAttribute("impersonatedLogin", impersonated);
        model.addAttribute("debugCapture", impersonated == null && debugCapture());
        model.addAttribute("dryRun", dryRun());
        model.addAttribute("dryRunReenable", dryRunReenable());
    }

    /**
     * Whether the logged-in member, out of dry run, may switch it back on (the shell's discreet banner); never for a
     * visitor, and false when it cannot be told.
     */
    private boolean dryRunReenable() {
        DryRunMembers dryRun = dryRunMembers.getIfAvailable();
        return ApiClient.hasSession() && dryRun != null && dryRun.isCurrentReenableable();
    }

    /** Whether the logged-in member is in dry run; never for a visitor, and false when it cannot be told. */
    private boolean dryRun() {
        DryRunMembers dryRun = dryRunMembers.getIfAvailable();
        return ApiClient.hasSession() && dryRun != null && dryRun.isCurrentActive();
    }

    /**
     * Whether the logged-in member is in debug mode, their page then capturing its OBS and Twitchat exchanges; never
     * for a visitor, nor for an admin impersonating a member (the caller checks): their browser is not the member's.
     */
    private boolean debugCapture() {
        DebugMembers debug = debugMembers.getIfAvailable();
        return ApiClient.hasSession() && debug != null && debug.isCurrentActive();
    }

    /** What the degraded banner shows; not degraded without a {@link DegradedState} (or a view from it). */
    private DegradedView degradedView() {
        DegradedState state = degradedState.getIfAvailable();
        DegradedView view = state == null ? null : state.current();
        return view == null ? DegradedView.NONE : view;
    }

    /**
     * Whom an admin impersonating a member is logged in as (the banner under the app bar), "—" when
     * their JWT tells no login; null when the session isn't impersonating (see ImpersonationController).
     */
    static String impersonatedLogin() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)
                || !ImpersonationController.impersonating(attributes.getRequest())) return null;
        String login = ApiClient.currentLogin();
        return login == null ? "—" : login;
    }

    /** Whether the visitor is logged in as a Catapult admin: they get the admin button and page. */
    public boolean isAdmin() {
        return ApiClient.hasSession() && apiService.isAdmin();
    }

    /**
     * The channels the member can act on, for the navbar, and whether it shows the premium entry; none
     * (and no entry) when logged out or when the API fails. Fetched by the page once shown, so a full
     * load never waits on catapult-api for them.
     */
    public List<ChannelDto> navChannels(Model model) {
        ChannelListResponse list = ApiClient.hasSession() ? apiService.channelList() : null;
        List<ChannelDto> channels = list == null ? List.of() : list.channels();
        model.addAttribute("navChannels", channels);
        model.addAttribute("navPremium", list != null && list.premiumUi());
        return channels;
    }

    /** Whether premium is shown to the logged-in member (experiment premium.ui); false when the API fails. */
    public boolean premiumShown() {
        ChannelListResponse list = ApiClient.hasSession() ? apiService.channelList() : null;
        return list != null && list.premiumUi();
    }

    /** An error, a member's page or an unknown one is not indexed; the channel's title names it. */
    private Seo seo(Model model, String page, Locale locale) {
        if (Boolean.TRUE.equals(model.getAttribute("error"))) {
            String error = message((String) model.getAttribute("errorTitle"), null, locale);
            return new Seo(message("page.title.error", new Object[]{error}, locale), null, null, false);
        }
        SpaPage spaPage = SiteCatalog.page(page).orElseThrow();
        Object[] titleArgs = spaPage.isDynamic() ? new Object[]{model.getAttribute("username")} : null;
        String title = message(spaPage.getTitleKey(), titleArgs, locale);
        if (!spaPage.isIndexed()) {
            return new Seo(title, null, null, false);
        }
        return new Seo(title, message(spaPage.getDescriptionKey(), null, locale), absoluteUrl("/" + page), true);
    }

    private String message(String key, Object[] args, Locale locale) {
        return messageSource.getMessage(key, args, key, locale);
    }

    /** {@code path} on this site's own origin, as the visitor (behind the proxy in front) reached it; null outside a request. */
    static String absoluteUrl(String path) {
        if (RequestContextHolder.getRequestAttributes() == null) {
            return null;
        }
        return ServletUriComponentsBuilder.fromCurrentContextPath().path(path).toUriString();
    }

    /**
     * The member's game summary as the chat bots read it, on this site's origin: authenticated by {@code readToken} in
     * its query, a read-only personal token just generated or the placeholder standing for it. Null outside a request.
     */
    static String summaryUrl(String readToken) {
        String summary = absoluteUrl("/api/me/game/summary");
        return summary == null ? null : summary + "?token=" + readToken;
    }

    private Map<String, String> titles(Locale locale) {
        return SiteCatalog.PAGES.stream().collect(Collectors.toMap(
                SpaPage::getId,
                page -> message(page.getTitleKey(), null, locale)));
    }

    /** The page-specific model of a static page, then the shared one. */
    public void fill(Model model, String page, Locale locale) throws IOException {
        switch (page) {
            case "privacy" -> privacy(model, locale);
            default -> { }
        }
        defaultAttr(model, page, locale);
    }

    /** Whom the visitor is, for /login and /join: a member goes to their own channel instead. */
    public static String loggedInChannelPath() {
        String login = ApiClient.currentLogin();
        return login == null ? null : "/channel/" + login;
    }

    /** What /login says about a failed login: {@code not_whitelisted}, else {@code generic}; null without an error. */
    public void login(Model model, String error) {
        model.addAttribute("loginError", error == null ? null : "not_whitelisted".equals(error) ? "not_whitelisted" : "generic");
    }

    /**
     * What /join says: the invite code when well formed (it ends up in a link), and the failure
     * catapult-api sent ({@code invalid_invite}, {@code alpha_full}, else {@code generic}; null without one).
     */
    public void join(Model model, String invite, String error) {
        model.addAttribute("inviteCode", invite != null && INVITE_CODE.matcher(invite).matches() ? invite : null);
        model.addAttribute("joinError", error == null ? null
                : "invalid_invite".equals(error) || "alpha_full".equals(error) ? error : "generic");
    }

    /**
     * The privacy policy in the visitor's language (English when it has no translation), and
     * when that file last changed, as recorded in the build info (epoch when unknown).
     */
    public void privacy(Model model, Locale locale) throws IOException {
        String language = locale.getLanguage();
        Resource policy = privacyPolicy(language);
        if (!policy.exists()) {
            language = DEFAULT_PRIVACY_LANGUAGE;
            policy = privacyPolicy(language);
        }

        String lastUpdateKey = "privacy.%s.last-update".formatted(language);
        Instant lastUpdate = buildProperties
                .map(properties -> properties.get(lastUpdateKey))
                .map(Instant::parse)
                .orElse(Instant.EPOCH);

        model.addAttribute("privacy", new String(policy.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        model.addAttribute("lastUpdate", lastUpdate);
    }

    private static Resource privacyPolicy(String language) {
        return new ClassPathResource("lang/privacy/%s.html".formatted(language));
    }

    /**
     * The dashboard model. Only its owner and moderators see a channel (catapult-api refuses anyone
     * else), and both may change its settings; the integration cards are the owner's alone.
     *
     * @return 0 when filled; else the error page's status, the model left unfilled: 401 for a
     *         visitor, 404 for a member when catapult-api answers nothing (an unknown channel, one
     *         they may not see, or catapult-api down — it doesn't say which)
     */
    public int channel(Model model, String username, int page, String status, String source) {
        model.addAttribute("username", username);
        var channelPage = apiService.channelPage(username, page, status, source);
        if (channelPage == null) {
            return ApiClient.hasSession() ? HttpStatus.NOT_FOUND.value() : HttpStatus.UNAUTHORIZED.value();
        }
        model.addAttribute("channelPage", channelPage);
        model.addAttribute("newFeatures", ApiClient.hasSession() ? NewFeatures.unseen(apiService) : Set.of());
        // Settings catapult-api failed to give: the settings tab says so, the rest of the page still shows.
        var settings = apiService.channelSettings(username);
        model.addAttribute("channelSettings", settings);
        model.addAttribute("settingsUnavailable", settings == null);
        // The title fields' help and live check: the title as the member's experiments open it
        TemplateScope titleScope = MemberTemplateScopes.title(settings);
        model.addAttribute("titleTemplateScope", titleScope);
        model.addAttribute("titleTemplateScopeJson", TemplateScopes.json(titleScope));
        model.addAttribute("dtddMapping", apiService.dtddMappingStatus(username));
        if (channelPage.isOwner()) {
            // Null when catapult-api fails to give it: the status card then shows no emergency, the rest still counts.
            model.addAttribute("channelEmergency", apiService.channelEmergency(username));
            var twitchatEvents = channelPage.twitchat() == null ? Map.<String, List<TwitchatEventActionDto>>of()
                    : apiService.twitchatEvents(username);
            // Only when there is something to put the widget's token in: OBS.
            if (channelPage.obs() != null) {
                var widget = apiService.twitchatSettings(username);
                // The token is a capability: it goes in the link only, never in a log.
                String token = widget == null ? null : widget.widgetToken();
                if (token != null) {
                    model.addAttribute("widgetUrl", absoluteUrl("/widget/obs/" + token));
                } else {
                    model.addAttribute("widgetUnavailable", true);
                }
            }
            var commands = apiService.enabledChatCommands();
            // The read-only token is never known here (shown once, when generated): its placeholder stands in, which
            // channel-command-migration.js swaps for a token generated on the page.
            String summaryUrl = summaryUrl(message("channel.read_token.placeholder", null, LocaleContextHolder.getLocale()));
            model.addAttribute("summaryUrl", summaryUrl);
            model.addAttribute("commandMigration", CommandMigration.of(commands, summaryUrl,
                    message("channel.commands.migration.empty", null, LocaleContextHolder.getLocale())));
            Set<String> eventExperiments = MemberTemplateScopes.eventExperiments(settings);
            if (channelPage.webhooks() != null) {
                model.addAttribute("discordTemplate",
                        DiscordMessageScopes.of(channelPage.webhooks().eventTypes(), eventExperiments));
            }
            var cards = IntegrationCards.of(channelPage, twitchatEvents, twitchatEventForms, eventExperiments);
            model.addAttribute("integrations", IntegrationCards.integrationsTab(cards));
            model.addAttribute("apiIntegrations", IntegrationCards.apiTab(cards));
            model.addAttribute("notificationChannels", apiService.notificationChannels());
            model.addAttribute("dangerZone",
                    DangerZoneView.of(apiService.accountInfo(), apiService.accountDeletionDelayDays()));
            model.addAttribute("invite", apiService.invitePage());
        }
        return 0;
    }

    /**
     * The OBS dock model (see {@link ObsDock}): the channel's page and settings, and the binding of the
     * game it plays now (null when none). A visitor who is logged out gets the dock's own login prompt
     * ({@code dockLogin}) rather than the 401 error page: the dock has no app bar to log in from.
     * Returns 404 for a channel the member can't reach, else 0.
     */
    public int channelDock(Model model, String username) {
        model.addAttribute("username", username);
        if (!ApiClient.hasSession()) {
            model.addAttribute("dockLogin", true);
            return 0;
        }
        var channelPage = apiService.channelPage(username, 0, null, null);
        if (channelPage == null) {
            return HttpStatus.NOT_FOUND.value();
        }
        model.addAttribute("channelPage", channelPage);
        model.addAttribute("channelSettings", apiService.channelSettings(username));
        boolean bound = channelPage.currentGame() != null && channelPage.currentGame().bindingId() != null;
        model.addAttribute("currentBinding", bound ? apiService.currentBinding(username) : null);
        return 0;
    }

    /**
     * The admin page model: the members tab's first page of accounts (null when catapult-api fails), the
     * admin's own account id, which the tab won't let them delete, and the tabs' "new" dots.
     */
    public void admin(Model model) {
        admin(model, "", 0);
    }

    /** The admin model with the members tab on {@code page} of the members matching {@code q} (blank: all). */
    public void admin(Model model, String q, int page) {
        model.addAttribute("q", q);
        model.addAttribute("adminMembers", apiService.adminMembers(q, page));
        model.addAttribute("currentUserId", apiService.currentUserId());
        model.addAttribute("newFeatures", NewFeatures.unseen(apiService));
    }

    /** The notifications page model: the member's page of history, null when catapult-api fails. */
    public void notifications(Model model, int page) {
        model.addAttribute("notifications", apiService.notifications(page));
        model.addAttribute("notificationChannels", apiService.notificationChannels());
    }

    /** The premium page model: the member's status (null when catapult-api fails) and each interval ready to display. */
    public void premium(Model model) {
        PremiumStatusDto status = apiService.premiumStatus();
        model.addAttribute("premium", status);
        if (status != null) {
            PremiumOfferDto offer = status.offer();
            model.addAttribute("premiumFree", PremiumDuration.of(offer.freeIntervalSeconds()));
            model.addAttribute("premiumPremium", PremiumDuration.of(offer.premiumIntervalSeconds()));
            model.addAttribute("premiumDegradedFree", PremiumDuration.of(offer.degradedFreeIntervalSeconds()));
            model.addAttribute("premiumDegradedPremium", PremiumDuration.of(offer.degradedPremiumIntervalSeconds()));
        }
    }

    /** Error page model for the status the servlet container forwarded (500 when absent). */
    public void error(Model model, HttpServletRequest request) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        error(model, status instanceof Integer code ? code : HttpStatus.INTERNAL_SERVER_ERROR.value());
    }

    public void error(Model model, int code) {
        String prefix = DESCRIBED_ERRORS.contains(code) ? "error." + code : "error.generic";

        model.addAttribute("errorCode", code);
        model.addAttribute("errorEyebrow", "error.eyebrow");
        model.addAttribute("errorTitle", prefix + ".title");
        model.addAttribute("errorDescription", prefix + ".description");
    }
}
