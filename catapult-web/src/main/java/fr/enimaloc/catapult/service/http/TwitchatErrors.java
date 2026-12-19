package fr.enimaloc.catapult.service.http;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.error.ErrorCode;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the Twitchat event editor shows of catapult-api's answer to a save or a test of an event's payloads. */
public final class TwitchatErrors {

    /** A refused template's path: its payload's index, then the JSON path in that payload's data. */
    private static final Pattern PAYLOAD_PATH = Pattern.compile("\\$\\[(\\d{1,9})]\\.?(.*)");

    private TwitchatErrors() {
    }

    /**
     * No error when it went through; refused payloads are the problem's list; strings refused for their template
     * language are each problem on its payload, at its path in it, told in the member's language; any other refusal
     * is one error with this app's own text for its code, else naming the status.
     */
    public static List<TwitchatValidationError> of(ApiClient.Result<Void> result, ApiErrorText errorText) {
        if (result.ok()) return List.of();
        ApiError error = result.error();
        if (error != null && error.code() == ErrorCode.TWITCHAT_INVALID_PAYLOAD) {
            TwitchatValidationError[] listed = error.property("errors", TwitchatValidationError[].class);
            if (listed != null) return List.of(listed);
        }
        List<ApiErrorText.TemplateProblemText> problems = errorText.templateProblems(error,
                LocaleContextHolder.getLocale());
        if (!problems.isEmpty()) return problems.stream().map(TwitchatErrors::onItsPayload).toList();
        return List.of(new TwitchatValidationError(-1, "",
                errorText.text(error, LocaleContextHolder.getLocale()).orElse("HTTP " + result.status())));
    }

    /** {@code $[1].actions[0].label} → payload 1, {@code actions[0].label}; any other on the event, its path told. */
    private static TwitchatValidationError onItsPayload(ApiErrorText.TemplateProblemText problem) {
        String path = problem.path() == null ? "" : problem.path();
        Matcher matcher = PAYLOAD_PATH.matcher(path);
        if (matcher.matches()) {
            return new TwitchatValidationError(Integer.parseInt(matcher.group(1)), matcher.group(2), problem.text());
        }
        return new TwitchatValidationError(-1, "", problem.line());
    }
}
