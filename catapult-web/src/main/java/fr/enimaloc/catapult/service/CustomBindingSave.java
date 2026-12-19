package fr.enimaloc.catapult.service;

import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.http.ApiError;

/**
 * How catapult-api answered a custom binding's creation or edit: its {@code status}, the saved {@code body} when it
 * took it, else the error {@code code} to translate (name_taken, limit_reached, invalid) when it told one, and its
 * whole problem ({@code error}, null when none came), whose extensions a refusal may need (a TEMPLATE_INVALID's
 * problems).
 */
public record CustomBindingSave<T>(int status, T body, ErrorCode code, ApiError error) {

    public CustomBindingSave(int status, T body, ErrorCode code) {
        this(status, body, code, null);
    }

    public boolean ok() {
        return status >= 200 && status < 300;
    }
}
