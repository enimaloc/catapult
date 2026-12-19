package fr.enimaloc.catapult.getter;

/**
 * Marks a detection someone asked for (the recheck button, {@code @bot refresh}): providers that keep a presence
 * between cycles read it fresh instead. Bound to the detecting thread for the duration of the run.
 */
public final class FreshDetection {

    private static final ThreadLocal<Boolean> REQUIRED = new ThreadLocal<>();

    private FreshDetection() {
    }

    /** Runs {@code run}, as a fresh detection when {@code fresh}. */
    public static void runIf(boolean fresh, Runnable run) {
        if (!fresh) {
            run.run();
            return;
        }
        Boolean previous = REQUIRED.get();
        REQUIRED.set(Boolean.TRUE);
        try {
            run.run();
        } finally {
            if (previous == null) {
                REQUIRED.remove();
            } else {
                REQUIRED.set(previous);
            }
        }
    }

    public static boolean required() {
        return Boolean.TRUE.equals(REQUIRED.get());
    }
}
