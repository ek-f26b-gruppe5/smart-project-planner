package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Unit tests for InputRules: cleaning text, names, descriptions and periods. */
class InputRulesTest {

    private static final String NAME_REQUIRED = "Giv det et navn.";
    private static final LocalDate START = LocalDate.of(2027, 3, 1);

    /** Text with spaces at the ends, or null, is cleaned. */
    @ParameterizedTest(name = "\"{0}\" → \"{1}\"")
    @CsvSource(value = {"'  Navn  ', Navn", "'', ''", "NULL, ''"}, nullValues = "NULL")
    void clean_text_returnsTrimmedText(String text, String expected) {
        // Act
        String cleaned = InputRules.clean(text);

        // Assert
        assertEquals(expected, cleaned);
    }

    /** An empty name → the message the service passed in. */
    @Test
    void requireName_empty_throwsGivenMessage() {
        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> InputRules.requireName("", NAME_REQUIRED));
        assertEquals(NAME_REQUIRED, ex.getMessage());
    }

    /** A name of exactly 100 characters is allowed; 101 → the shared length message. */
    @Test
    void requireName_tooLong_throwsLengthMessage() {
        // Arrange
        String longest = "a".repeat(InputRules.MAX_NAME_LENGTH);

        // Act + Assert
        assertDoesNotThrow(() -> InputRules.requireName(longest, NAME_REQUIRED));
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> InputRules.requireName(longest + "a", NAME_REQUIRED));
        assertEquals(InputRules.NAME_TOO_LONG, ex.getMessage());
    }

    /** A description of 1001 characters → the shared length message; an empty one is fine. */
    @Test
    void requireDescription_tooLong_throwsLengthMessage() {
        // Arrange
        String tooLong = "a".repeat(InputRules.MAX_DESCRIPTION_LENGTH + 1);

        // Act + Assert
        assertDoesNotThrow(() -> InputRules.requireDescription(""));
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> InputRules.requireDescription(tooLong));
        assertEquals(InputRules.DESCRIPTION_TOO_LONG, ex.getMessage());
    }

    /** A missing start, a missing deadline, or a deadline before the start → its own message. */
    @Test
    void requirePeriod_invalid_throwsMatchingMessage() {
        // Act
        InvalidInputException noStart = assertThrows(InvalidInputException.class,
                () -> InputRules.requirePeriod(null, START));
        InvalidInputException noDeadline = assertThrows(InvalidInputException.class,
                () -> InputRules.requirePeriod(START, null));
        InvalidInputException backwards = assertThrows(InvalidInputException.class,
                () -> InputRules.requirePeriod(START, START.minusDays(1)));

        // Assert
        assertEquals(InputRules.START_DATE_REQUIRED, noStart.getMessage());
        assertEquals(InputRules.DEADLINE_REQUIRED, noDeadline.getMessage());
        assertEquals(InputRules.DEADLINE_BEFORE_START, backwards.getMessage());
    }

    /** A one-day period (start = deadline) is allowed. */
    @Test
    void requirePeriod_sameDay_passes() {
        // Act + Assert
        assertDoesNotThrow(() -> InputRules.requirePeriod(START, START));
    }
}
