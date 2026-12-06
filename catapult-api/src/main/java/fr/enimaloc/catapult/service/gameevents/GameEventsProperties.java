package fr.enimaloc.catapult.service.gameevents;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Settings of the achievement and stat events ({@code catapult.game-events.*}). */
@Component
@ConfigurationProperties("catapult.game-events")
@Getter
@Setter
public class GameEventsProperties {
    /** Seconds between two readings of a premium member. */
    private int premiumIntervalSeconds = 30;
    /** Seconds between two readings of any other member. */
    private int freeIntervalSeconds = 120;
    /** Share of a quota shared with interactive reads the poller may use (0..1). */
    private double pollerShare = 0.5;
    /** More new achievements than this in one reading are a sync, not play: a new baseline, nothing sent. */
    private int burstLimit = 10;
    /** More new matches than this in one reading are a sync, not play: a new baseline, no match sent. */
    private int matchBurstLimit = 5;
    /** Seconds the finished matches are still read after a session ends, for the last match of the stream. */
    private int matchGraceSeconds = 300;
    /** Event rules per game card. */
    private int maxRulesPerCard = 10;
}
