package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.service.enrichment.RefusedLocally;
import fr.enimaloc.catapult.service.enrichment.UpstreamBudgetExceededException;
import fr.enimaloc.catapult.service.enrichment.chess.ChessUnavailableException;
import fr.enimaloc.catapult.service.enrichment.osu.OsuExceptions;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ReaderSupportTest {

    private static ReadResult.Skipped skipped(RuntimeException failure) {
        ReadResult result = ReaderSupport.guarded(ProviderKey.CHESS, () -> {
            throw failure;
        });
        assertThat(result).isInstanceOf(ReadResult.Skipped.class);
        return (ReadResult.Skipped) result;
    }

    @Test
    void aRefusalBeforeAnyRequestIsALocalSkip() {
        assertThat(skipped(new UpstreamBudgetExceededException(Duration.ofSeconds(5))).refusedLocally()).isTrue();
        assertThat(skipped(new OsuExceptions.NotSent()).refusedLocally()).isTrue();
        assertThat(OsuExceptions.NotSent.class).isAssignableTo(RefusedLocally.class);
        // wrapped: the cause tells
        assertThat(skipped(new IllegalStateException(new OsuExceptions.NotSent())).refusedLocally()).isTrue();
    }

    @Test
    void anyOtherFailureIsNotALocalSkip() {
        assertThat(skipped(new ChessUnavailableException("the site answered 503")).refusedLocally()).isFalse();
        assertThat(skipped(new IllegalStateException("boom")).refusedLocally()).isFalse();
        assertThat(new ReadResult.Skipped("absent").refusedLocally()).isFalse();
    }
}
