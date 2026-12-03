package fr.enimaloc.catapult.service.gameevents;

import java.math.BigDecimal;

/** A stat as read: its name, its value as a number (null when it is not one, a rank) and as shown. */
public record StatValue(String name, BigDecimal number, String display) {

    /** A number, shown without trailing zeros. */
    public static StatValue of(String name, Number value) {
        if (value == null) {
            return null;
        }
        BigDecimal number = new BigDecimal(value.toString());
        return new StatValue(name, number, number.stripTrailingZeros().toPlainString());
    }
}
