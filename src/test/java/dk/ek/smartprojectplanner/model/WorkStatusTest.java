package dk.ek.smartprojectplanner.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Unit tests for WorkStatus: the codes and their Danish labels. */
class WorkStatusTest {

    /**
     * Exactly the three agreed codes, in the order a subproject moves through them.
     * The status dropdowns list WorkStatus.values(), so this order is the order the user sees.
     */
    @Test
    void values_areTheThreeCodesInOrder() {
        // Act + Assert
        assertArrayEquals(
                new WorkStatus[]{WorkStatus.NOT_STARTED, WorkStatus.IN_PROGRESS, WorkStatus.DONE},
                WorkStatus.values());
    }

    /**
     * Each code → its Danish label for the views.
     */
    @Test
    void getLabel_returnsDanishText() {
        // Act + Assert
        assertEquals("Ikke startet", WorkStatus.NOT_STARTED.getLabel());
        assertEquals("I gang", WorkStatus.IN_PROGRESS.getLabel());
        assertEquals("Færdig", WorkStatus.DONE.getLabel());
    }
}
