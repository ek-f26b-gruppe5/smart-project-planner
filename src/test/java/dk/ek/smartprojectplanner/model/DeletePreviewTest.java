package dk.ek.smartprojectplanner.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Unit tests for DeletePreview: the sentence the delete dialog shows about what goes with an item (US8). */
class DeletePreviewTest {

    /**
     * Each item and count gives the expected Danish sentence, with singular, plural and the hours only when there are any.
     */
    @ParameterizedTest(name = "{0} {1}/{2}/{3}, {4} t → \"{5}\"")
    @CsvSource(delimiter = '|', value = {
            "projekt    | 2 | 3 | 1 | 24 | Projektet og dets 2 delprojekter, 3 opgaver og 1 delopgave (24 timer) slettes.",
            "projekt    | 1 | 1 | 0 | 0  | Projektet og dets 1 delprojekt og 1 opgave slettes.",          // no hours: left out
            "projekt    | 0 | 0 | 0 | 0  | Projektet slettes.",                                           // an empty project
            "delprojekt | 0 | 2 | 0 | 24 | Delprojektet og dets 2 opgaver (24 timer) slettes.",
            "opgave     | 0 | 0 | 1 | 6  | Opgaven og dens 1 delopgave (6 timer) slettes.",              // "dens" for a task
            "opgave     | 0 | 0 | 0 | 1  | Opgaven (1 time) slettes.",                                   // singular "time"
            "delopgave  | 0 | 0 | 0 | 6  | Delopgaven (6 timer) slettes."
    })
    void getConsequence_counts_returnsExpectedSentence(String kind, int subProjects, int tasks, int subtasks,
                                                       int hours, String expected) {
        // Arrange
        DeletePreview preview = new DeletePreview(kind, "Navn", "/x/1/delete", "/projects/1",
                subProjects, tasks, subtasks, hours);

        // Act
        String sentence = preview.getConsequence();

        // Assert
        assertEquals(expected, sentence);
    }
}