package fr.enimaloc.catapult.getter;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FreshDetectionTest {

    @Test
    void requiredOnlyInsideFreshRun() {
        AtomicBoolean inside = new AtomicBoolean();

        FreshDetection.runIf(true, () -> inside.set(FreshDetection.required()));

        assertThat(inside).isTrue();
        assertThat(FreshDetection.required()).isFalse();
    }

    @Test
    void notRequiredWhenRunIfFalse() {
        AtomicBoolean inside = new AtomicBoolean(true);

        FreshDetection.runIf(false, () -> inside.set(FreshDetection.required()));

        assertThat(inside).isFalse();
    }

    @Test
    void clearedAfterException() {
        assertThatThrownBy(() -> FreshDetection.runIf(true, () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(FreshDetection.required()).isFalse();
    }
}
