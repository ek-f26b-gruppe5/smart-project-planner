package dk.ek.smartprojectplanner.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Unit tests for Competence (US14). */
class CompetenceTest {

    /**
     * Two competences with the same id are equal, whatever their names, so lists can be compared.
     */
    @Test
    void equals_sameId_isEqual() {
        // Act + Assert
        assertEquals(new Competence(3, "Frontend"), new Competence(3, "Frontend (ny)"));
        assertNotEquals(new Competence(3, "Frontend"), new Competence(5, "Frontend"));
    }
}