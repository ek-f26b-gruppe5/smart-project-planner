package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.Project;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Unit tests for ProjectOverview: how much of the project is "Færdig" (F4). */
class ProjectOverviewTest {

    /** The finished share of the hours, rounded to whole percent; a project without hours is 0 %. */
    @ParameterizedTest(name = "{0} t, {1} t left → {2} %")
    @CsvSource({
            "18, 18, 0",      // nothing done
            "18, 9, 50",      // half done
            "18, 0, 100",     // all done
            "3, 2, 33",       // rounded down
            "3, 1, 67",       // rounded up
            "0, 0, 0"         // no hours: 0 %, not a division by zero
    })
    void getDonePercent_hoursAndRemaining_returnsRoundedShare(int hours, int remainingHours, int expected) {
        // Arrange
        ProjectOverview overview = new ProjectOverview(new Project(), List.of(), hours, remainingHours, null);

        // Act
        int percent = overview.getDonePercent();

        // Assert
        assertEquals(expected, percent);
    }
}
