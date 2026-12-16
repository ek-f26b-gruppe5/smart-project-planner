package dk.ek.smartprojectplanner.model.view;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Unit tests for HourFormat: hours with one decimal and a Danish decimal comma. */
class HourFormatTest {

    /**
     * Each number of hours gives the expected text.
     */
    @ParameterizedTest(name = "{0} → \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "7.5   | 7,5",     // decimal comma, not point
            "37    | 37,0",    // whole hours still get one decimal
            "0     | 0,0",     // nothing
            "12.34 | 12,3"     // more decimals: rounded to one
    })
    void hours_number_returnsDanishText(double hours, String expected) {
        // Act
        String text = HourFormat.hours(hours);

        // Assert
        assertEquals(expected, text);
    }
}
