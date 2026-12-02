package dk.ek.smartprojectplanner.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Unit tests for SubProjectStatus: the codes and their Danish labels. */
class SubProjectStatusTest {

    /**
     * Exactly the three agreed codes, in the order a subproject moves through them.
     */
    @Test
    void values_areTheThreeCodesInOrder() {
        // Act + Assert
        assertArrayEquals(
                new SubProjectStatus[]{SubProjectStatus.NOT_STARTED, SubProjectStatus.IN_PROGRESS, SubProjectStatus.DONE},
                SubProjectStatus.values());
    }

    /**
     * Each code → its Danish label for the views.
     */
    @Test
    void getLabel_returnsDanishText() {
        // Act + Assert
        assertEquals("Ikke startet", SubProjectStatus.NOT_STARTED.getLabel());
        assertEquals("I gang", SubProjectStatus.IN_PROGRESS.getLabel());
        assertEquals("Færdig", SubProjectStatus.DONE.getLabel());
    }
}
