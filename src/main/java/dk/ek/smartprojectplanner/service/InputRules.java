package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;

import java.time.LocalDate;

/**
 * The input rules several services share: cleaning text, the length of names and descriptions,
 * and a period with a start date and a deadline. The limits match the columns in schema.sql.
 */
public final class InputRules {

    static final int MAX_NAME_LENGTH = 100;           // VARCHAR(100)
    static final int MAX_DESCRIPTION_LENGTH = 1000;   // VARCHAR(1000)

    static final String NAME_TOO_LONG = "Navnet må højst være " + MAX_NAME_LENGTH + " tegn.";
    static final String DESCRIPTION_TOO_LONG = "Beskrivelsen må højst være " + MAX_DESCRIPTION_LENGTH + " tegn.";
    static final String START_DATE_REQUIRED = "Vælg en startdato.";
    static final String DEADLINE_REQUIRED = "Vælg en deadline.";
    static final String DEADLINE_BEFORE_START = "Deadline kan ikke ligge før startdatoen.";

    private InputRules() {
    }

    /**
     * @param text what the user typed; may be null
     * @return the text without spaces at the ends, or "" for null
     */
    static String clean(String text) {
        return text == null ? "" : text.trim();
    }

    /**
     * Checks a cleaned name: not empty, and no longer than the column allows.
     *
     * @param name            the cleaned name
     * @param requiredMessage the message for an empty name, e.g. "Giv projektet et navn."
     * @throws InvalidInputException if the name is empty or too long
     */
    static void requireName(String name, String requiredMessage) {
        if (name.isEmpty()) throw new InvalidInputException(requiredMessage);
        if (name.length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
    }

    /**
     * Checks a cleaned description: it may be empty, but no longer than the column allows.
     *
     * @param description the cleaned description
     * @throws InvalidInputException if the description is too long
     */
    static void requireDescription(String description) {
        if (description.length() > MAX_DESCRIPTION_LENGTH) throw new InvalidInputException(DESCRIPTION_TOO_LONG);
    }

    /**
     * Checks a period: both dates chosen, and the deadline not before the start.
     *
     * @param start    the start date; may be null
     * @param deadline the deadline; may be null
     * @throws InvalidInputException if a date is missing or the deadline is before the start
     */
    static void requirePeriod(LocalDate start, LocalDate deadline) {
        if (start == null) throw new InvalidInputException(START_DATE_REQUIRED);
        if (deadline == null) throw new InvalidInputException(DEADLINE_REQUIRED);
        if (deadline.isBefore(start)) throw new InvalidInputException(DEADLINE_BEFORE_START);
    }
}
