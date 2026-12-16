package dk.ek.smartprojectplanner.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Unit tests for User: the initials shown in the avatar, and the numbers worked out from the assigned tasks. */
class UserTest {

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
        User user = new User(1, name, "x@example.com", Role.EMPLOYEE);

        // Act
        String initials = user.getInitials();

        // Assert
        assertEquals(expected, initials);
    }

    // ---------- active tasks, next deadline and "Ledig" ----------

    /** A task (parentId null) or subtask with the given deadline and status. */
    private static Task task(int id, Integer parentId, String deadline, WorkStatus status) {
        return new Task(id, 1, parentId, "Opgave " + id, null, 4, LocalDate.parse(deadline), status);
    }

    /** An employee with the given tasks. */
    private static User employeeWith(List<Task> tasks) {
        User user = new User(2, "Mads Medarbejder", "mads@example.com", Role.EMPLOYEE);
        user.setAssignedTasks(tasks);
        return user;
    }

    /** No tasks → 0 active, no next deadline, and free ("Ledig"). */
    @Test
    void noTasks_isFreeWithNoDeadline() {
        // Arrange
        User user = employeeWith(List.of());

        // Act
        int count = user.getActiveTaskCount();

        // Assert
        assertEquals(0, count);
        assertNull(user.getNextDeadline());
        assertTrue(user.isFree());
    }

    /** A finished task is skipped: it doesn't count, and its earlier deadline isn't the next one. */
    @Test
    void doneTask_isSkippedInCountAndDeadline() {
        // Arrange: the finished task has the earliest deadline
        User user = employeeWith(List.of(
                task(1, null, "2027-03-01", WorkStatus.DONE),
                task(2, null, "2027-03-05", WorkStatus.IN_PROGRESS),
                task(3, null, "2027-03-10", WorkStatus.NOT_STARTED)));

        // Act
        int count = user.getActiveTaskCount();

        // Assert
        assertEquals(2, count);
        assertEquals(LocalDate.of(2027, 3, 5), user.getNextDeadline());
        assertEquals(List.of(2, 3), user.getActiveTasks().stream().map(Task::getId).toList());
        assertFalse(user.isFree());
    }

    /** Only finished tasks → free again, with no next deadline. */
    @Test
    void onlyDoneTasks_isFree() {
        // Arrange
        User user = employeeWith(List.of(task(1, null, "2027-03-01", WorkStatus.DONE)));

        // Act
        boolean free = user.isFree();

        // Assert
        assertTrue(free);
        assertNull(user.getNextDeadline());
    }

    /** A subtask counts like a task (decision by Isak, 11.12). */
    @Test
    void subtask_countsLikeATask() {
        // Arrange
        User user = employeeWith(List.of(task(101, 1, "2027-03-05", WorkStatus.NOT_STARTED)));

        // Act
        int count = user.getActiveTaskCount();

        // Assert
        assertEquals(1, count);
        assertEquals(LocalDate.of(2027, 3, 5), user.getNextDeadline());
    }

    /** null as the task list counts as no tasks, so the page never meets a null. */
    @Test
    void setAssignedTasks_null_countsAsNone() {
        // Arrange
        User user = employeeWith(null);

        // Act
        List<Task> tasks = user.getAssignedTasks();

        // Assert
        assertTrue(tasks.isEmpty());
        assertTrue(user.isFree());
    }

    /** null as the competence list (US14) → an empty list, so the page never meets a null. */
    @Test
    void setCompetences_null_isEmptyList() {
        // Arrange
        User user = new User(2, "Mads Medarbejder", "mads@example.com", Role.EMPLOYEE);

        // Act
        user.setCompetences(null);

        // Assert
        assertEquals(List.of(), user.getCompetences());
    }
}
