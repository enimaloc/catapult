package fr.enimaloc.catapult.service.http;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.error.ErrorCode;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.List;

/** What the Twitchat event editor shows of catapult-api's answer to a save or a test of an event's payloads. */
public final class TwitchatErrors {

    private TwitchatErrors() {
    }

    /**
     * No error when it went through; refused payloads are the problem's list; any other refusal is one error with
     * this app's own text for its code, else naming the status.
     */
    public static List<TwitchatValidationError> of(ApiClient.Result<Void> result, ApiErrorText errorText) {
        if (result.ok()) return List.of();
        ApiError error = result.error();
        if (error != null && error.code() == ErrorCode.TWITCHAT_INVALID_PAYLOAD) {
            TwitchatValidationError[] listed = error.property("errors", TwitchatValidationError[].class);
            if (listed != null) return List.of(listed);
        }
        return List.of(new TwitchatValidationError(-1, "",
                errorText.text(error, LocaleContextHolder.getLocale()).orElse("HTTP " + result.status())));
    }
}
