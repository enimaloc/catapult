package fr.enimaloc.catapult.service.http;

import fr.enimaloc.catapult.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * The user-facing text of a catapult-api problem: catapult-api's {@code detail} is English and never shown, so each
 * code that a server-rendered page shows has a message {@code api.error.<code>} in catapult-web's own bundles. A
 * {@link ErrorCode#TEMPLATE_INVALID} is told problem by problem ({@link #templateProblems}).
 */
@Component
@RequiredArgsConstructor
public class ApiErrorText {

    /** The message of each template problem's code: {@code template.problem.UNKNOWN_VARIABLE}. */
    public static final String TEMPLATE_PROBLEM_PREFIX = "template.problem.";
    /** The line after the listed problems when catapult-api listed only some: how many more ({@code {0}}). */
    public static final String TEMPLATE_PROBLEMS_MORE = "template.problems.more";

    private final MessageSource messages;

    /**
     * One problem a template was refused for, as the member reads it: its {@code text} (what, which name, at which
     * position from 1) and the JSON {@code path} of the string it is in (a Twitchat payload's), null for a single
     * text.
     */
    public record TemplateProblemText(String path, String text) {

        /** The text, after its path when it has one. */
        public String line() {
            return path == null || path.isEmpty() ? text : path + ": " + text;
        }
    }

    /**
     * The message of {@code error}'s code in {@code locale}; empty when there is no error, no known code or no message.
     * A {@link ErrorCode#TEMPLATE_INVALID} listing its problems is each of them, a line apiece.
     */
    public Optional<String> text(ApiError error, Locale locale, Object... args) {
        if (error == null || error.code() == null) {
            return Optional.empty();
        }
        List<String> problems = templateLines(error, locale);
        if (!problems.isEmpty()) {
            return Optional.of(String.join("\n", problems));
        }
        String key = "api.error." + error.code().code();
        String text = messages.getMessage(key, args, null, locale);
        // A source that falls back to the key itself has no message for it.
        return text == null || text.equals(key) ? Optional.empty() : Optional.of(text);
    }

    /**
     * The problems a {@link ErrorCode#TEMPLATE_INVALID} lists ({@code problems}: {@code {code, start, length, name,
     * path}}), each in its {@code template.problem.<code>} message with its name and its position from 1; a code
     * without a message reads as itself, and a last line tells how many more there are when catapult-api listed only
     * some ({@code moreProblems}). Empty for any other error, or one listing none.
     */
    public List<TemplateProblemText> templateProblems(ApiError error, Locale locale) {
        if (error == null || error.code() != ErrorCode.TEMPLATE_INVALID || error.problem() == null) {
            return List.of();
        }
        JsonNode listed = error.problem().get("problems");
        if (listed == null || !listed.isArray()) return List.of();
        List<TemplateProblemText> problems = new ArrayList<>();
        for (JsonNode problem : listed) {
            String code = string(problem.get("code"));
            if (code == null) continue;
            String name = string(problem.get("name"));
            JsonNode start = problem.get("start");
            // A position, never formatted as a number would be (1,234)
            String position = String.valueOf((start != null && start.isNumber() ? start.asInt() : 0) + 1);
            String text = messages.getMessage(TEMPLATE_PROBLEM_PREFIX + code,
                    new Object[]{name == null ? "" : name, position}, null, locale);
            problems.add(new TemplateProblemText(string(problem.get("path")),
                    text == null ? code + (name == null ? "" : " " + name) + " (" + position + ")" : text));
        }
        JsonNode more = error.problem().get("moreProblems");
        if (!problems.isEmpty() && more != null && more.isNumber() && more.asInt() > 0) {
            String count = String.valueOf(more.asInt());
            String text = messages.getMessage(TEMPLATE_PROBLEMS_MORE, new Object[]{count}, null, locale);
            problems.add(new TemplateProblemText(null, text == null ? "+" + count : text));
        }
        return problems;
    }

    /** {@link #templateProblems}, each as a line ({@link TemplateProblemText#line()}). */
    public List<String> templateLines(ApiError error, Locale locale) {
        return templateProblems(error, locale).stream().map(TemplateProblemText::line).toList();
    }

    private static String string(JsonNode node) {
        return node != null && node.isString() ? node.stringValue() : null;
    }
}
