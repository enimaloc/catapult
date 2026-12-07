package fr.enimaloc.catapult.service.gsi;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Settings of the Game State Integration reception ({@code catapult.gsi.*}). */
@Component
@ConfigurationProperties("catapult.gsi")
@Getter
@Setter
public class GsiProperties {
    /** Largest payload read: a bigger one is refused (413) before it is parsed. */
    private int maxBodyBytes = 262_144;
    /** Payloads a member may send per second; the ones over it are ignored. */
    private int payloadsPerSecond = 5;
    /**
     * Database lookups per second, for all members together, of a token not remembered: the ones over it are taken
     * as unknown without a lookup, so that random tokens cannot keep the database busy.
     */
    private int unknownLookupsPerSecond = 20;
    /** Seconds the last state of a game is kept after its last payload. */
    private int stateTtlSeconds = 600;
    /** Open state streams per member and game; the oldest is closed beyond it. */
    private int streamsPerGame = 5;
    /** Minutes a state stream stays open; the client then opens another, its token and access checked again. */
    private int streamTimeoutMinutes = 25;
}
