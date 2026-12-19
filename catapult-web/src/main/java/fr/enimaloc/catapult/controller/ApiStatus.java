package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.http.ApiClient;
import fr.enimaloc.catapult.service.http.ApiError;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import java.util.List;

/** How an action forwarded to catapult-api answers the browser: with catapult-api's own outcome. */
final class ApiStatus {

    /** The problems of a refused template, each told in the member's language, in the browser's problem. */
    static final String MESSAGES = "messages";

    private ApiStatus() {
    }

    /**
     * 204 when catapult-api took the action (any 2xx); its error status when it refused it (4xx) or
     * failed (5xx); 502 for anything else, as when it could not be reached at all.
     */
    static ResponseEntity<Void> answer(int status) {
        if (status >= 200 && status < 300) {
            return ResponseEntity.noContent().build();
        }
        if (status >= 400 && status < 600) {
            return ResponseEntity.status(status).build();
        }
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
    }

    /** {@link #answer(int)}, a text refused for its template language answering its problems ({@link #templateRefusal}). */
    static ResponseEntity<?> answer(ApiClient.Result<?> result, ApiErrorText text) {
        ProblemDetail refused = templateRefusal(result.status(), result.error(), text);
        return refused == null ? answer(result.status()) : ResponseEntity.status(refused.getStatus()).body(refused);
    }

    /**
     * The browser's problem for a text catapult-api refused for its template language ({@code TEMPLATE_INVALID}):
     * its {@code code}, and each problem told in the member's language with its position ({@value #MESSAGES}), for
     * the page to show; null for any other answer.
     */
    static ProblemDetail templateRefusal(int status, ApiError error, ApiErrorText text) {
        List<String> lines = text.templateLines(error, LocaleContextHolder.getLocale());
        if (lines.isEmpty()) return null;
        ProblemDetail problem = ProblemDetail.forStatus(status >= 400 && status < 600 ? status : 400);
        problem.setProperty(ErrorCode.PROPERTY, ErrorCode.TEMPLATE_INVALID.code());
        problem.setProperty(MESSAGES, lines);
        return problem;
    }
}
