package fr.enimaloc.catapult.service.stream.external;

/** The live streams could not be read (rejected token, rate limit, server or network failure). */
public class ExternalStreamsUnavailableException extends RuntimeException {

    public ExternalStreamsUnavailableException(String message) {
        super(message);
    }

    public ExternalStreamsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
