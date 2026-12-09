package dk.ek.smartprojectplanner.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Unit tests for EmployeeSummary: the initials shown in the avatar. */
class EmployeeSummaryTest {

    /**
     * Each name gives the expected initials.
     */
    @ParameterizedTest(name = "\"{0}\" → \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "Lea Leder        | LL",    // two words: first letter of each
            "Carla            | CA",    // one word: its first two letters
            "Bo               | BO",    // one word of exactly two letters
            "A                | A",     // one letter: just that letter
            "mads medarbejder | MM",    // lower case → upper case
            "Ida Marie Holm   | IM",    // three words: only the first two count
            "'  Lea   Leder  '| LL",    // extra spaces are ignored
            "'   '            | ''"     // blank name: no initials
    })
    void getInitials_name_returnsExpectedInitials(String name, String expected) {
        // Arrange
        EmployeeSummary summary = new EmployeeSummary(1, name, "x@example.com", Role.EMPLOYEE);

        // Act
        String initials = summary.getInitials();

        // Assert
        assertEquals(expected, initials);
    }
}