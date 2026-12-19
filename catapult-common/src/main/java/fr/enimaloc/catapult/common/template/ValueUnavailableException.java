package fr.enimaloc.catapult.common.template;

/** A known value that can't be read right now (a lazy title Twitch didn't answer for): the render is abandoned. */
public class ValueUnavailableException extends RuntimeException {

    private final String name;

    public ValueUnavailableException(String name) {
        super("Value unavailable: " + name);
        this.name = name;
    }

    /** The name of the value that couldn't be read. */
    public String name() {
        return name;
    }
}
