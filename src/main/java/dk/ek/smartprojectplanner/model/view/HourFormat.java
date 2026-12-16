package dk.ek.smartprojectplanner.model.view;

import java.util.Locale;

/**
 * Formats hours the way every page shows them: one decimal and a Danish decimal comma, e.g. "7,5".
 * The view classes add their own unit, such as " t" or " t/dag".
 */
final class HourFormat {

    private static final Locale DANISH = Locale.forLanguageTag("da-DK");

    private HourFormat() {
    }

    /**
     * @param hours the hours to show
     * @return the hours with one decimal and a decimal comma, e.g. "7,5"
     */
    static String hours(double hours) {
        return String.format(DANISH, "%.1f", hours);
    }
}
