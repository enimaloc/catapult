package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.VariableDef;
import fr.enimaloc.catapult.service.http.ApiError;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** The template language's texts: every name of the catalogue and every problem told in each language. */
class TemplateMessagesTest {

    private static final Pattern HELP_KEY = Pattern.compile("#\\{(template\\.[a-z_.]+)");

    /** Every message key the catalogue, the problems and the help fragment use. */
    static Set<String> keys() throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        for (TemplateScope scope : ScopeSnapshotTest.catalogue()) {
            scope.variables().stream().map(VariableDef::descriptionKey).forEach(keys::add);
            scope.conditions().stream().map(VariableDef::descriptionKey).forEach(keys::add);
        }
        for (TemplateProblem.Code code : TemplateProblem.Code.values()) {
            keys.add(ApiErrorText.TEMPLATE_PROBLEM_PREFIX + code.name());
        }
        keys.add(ApiErrorText.TEMPLATE_PROBLEMS_MORE);
        try (InputStream in = TemplateMessagesTest.class.getResourceAsStream("/templates/fragments/template-help.html")) {
            assertThat(in).as("template-help.html").isNotNull();
            Matcher matcher = HELP_KEY.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            while (matcher.find()) keys.add(matcher.group(1));
        }
        return keys;
    }

    @ParameterizedTest
    @ValueSource(strings = {"messages.properties", "messages_en.properties", "messages_fr.properties"})
    void everyTemplateKey_isInEachBundle(String bundle) throws IOException {
        Properties messages = load(bundle);

        List<String> missing = new ArrayList<>();
        for (String key : keys()) {
            if (messages.getProperty(key) == null || messages.getProperty(key).isBlank()) missing.add(key);
        }
        assertThat(missing).as("missing in " + bundle).isEmpty();
        assertThat(keys()).contains("template.var.GAME_NAME", "template.var.@GUEST_STARS", "template.cond.HAS_TW",
                "template.var.ACHIEVEMENT_NAME", "template.problem.UNKNOWN_VARIABLE");
    }

    /** TITLE is the title before the change in a title, and the one on Twitch now in an event message. */
    @ParameterizedTest
    @ValueSource(strings = {"messages.properties", "messages_en.properties", "messages_fr.properties"})
    void theTitleVariable_isToldForTheTitleAndForTheEvents(String bundle) throws IOException {
        String title = load(bundle).getProperty("template.var.TITLE");

        assertThat(title).contains("Twitch");
        assertThat(title.toLowerCase(java.util.Locale.ROOT)).containsAnyOf("before", "avant");
    }

    @ParameterizedTest
    @ValueSource(strings = {"messages.properties", "messages_en.properties", "messages_fr.properties"})
    void theSupersededHelpers_areGone(String bundle) throws IOException {
        Properties messages = load(bundle);

        assertThat(messages.stringPropertyNames()).doesNotContain("channel.settings.stream_title.template_helper",
                "channel.webhooks.discord_content.help", "channel.connections.twitchat.event.variables",
                "channel.title.helper_conditions", "channel.title.helper_drops", "channel.title.helper_guest_stars",
                "channel.title.helper_guest_stars_condition");
    }

    @Test
    void aRefusedTemplate_isToldInTheMembersLanguage_withItsPosition() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasenames("lang/messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        ApiErrorText text = new ApiErrorText(source);
        ApiError refused = new ApiError(ErrorCode.TEMPLATE_INVALID, "Invalid template", JsonMapper.builder().build()
                .readTree("{\"code\":\"template_invalid\",\"problems\":[{\"code\":\"UNKNOWN_VARIABLE\",\"start\":0,"
                        + "\"length\":8,\"name\":\"NOPE\",\"path\":null}]}"));

        assertThat(text.templateLines(refused, Locale.ENGLISH)).containsExactly("Unknown variable NOPE (position 1)");
        assertThat(text.templateLines(refused, Locale.FRENCH)).containsExactly("Variable inconnue NOPE (position 1)");
    }

    private static Properties load(String bundle) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = TemplateMessagesTest.class.getResourceAsStream("/lang/" + bundle)) {
            assertThat(in).as(bundle).isNotNull();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
