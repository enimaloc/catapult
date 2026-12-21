package fr.enimaloc.catapult.service.experiment.observation;

/** An observation the rules refuse; {@link #reason()} is the i18n key the admin shows. */
public class ObservationRefusedException extends RuntimeException {

    private final String reason;

    public ObservationRefusedException(String reason) {
        super(reason);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
