package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

/** Integration tests for TaskRepository against H2; h2init.sql resets the data before each test. */
@JdbcTest
@ActiveProfiles("test")
@Import(TaskRepository.class)
@Sql(scripts = "/h2init.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class TaskRepositoryTest {

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** A new task in the design subproject, with a deadline inside its period. */
    private Task newTask(Integer parentTaskId, int hours) {
        return new Task(null, DESIGN_SUBPROJECT_ID, parentTaskId, NEW_TASK_NAME, "Kurv og betaling",
                hours, LocalDate.of(2027, 3, 15), SubProjectStatus.NOT_STARTED);
    }

    /**
     * Save multiple users, then look them up
     */
    @Test
    void saveTask_insertsMultipleAssignedUsersIntoTaskUser() {
        Task task = newTask(null, 12);
        task.setUserIds(List.of(1, 2));

        int createdTaskId = taskRepository.save(task);
        taskRepository.saveTaskUsers(createdTaskId, task.getUserIds());

        List<Integer> savedUserIds = jdbcTemplate.queryForList(
                "SELECT user_id FROM task_user WHERE task_id = ? ORDER BY user_id",
                Integer.class,
                createdTaskId
        );
        assertEquals(List.of(1, 2), savedUserIds);
    }

    /**
     * Create test for not saving anything in the join table if User Id list is empty
     */
    @Test
    void saveTask_insertsNoRowsInTaskUser_whenUserIdsIsEmpty() {
        Task task = newTask(null, 8);
        task.setUserIds(List.of());

        int createdTaskId = taskRepository.save(task);
        taskRepository.saveTaskUsers(createdTaskId, task.getUserIds());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM task_user WHERE task_id = ?",
                Integer.class,
                createdTaskId
        );
        assertEquals(0, count);
    }

    /**
     * Test new subtask with parent and insert list of user ids
     */
    @Test
    void saveSubtask_setsParentTaskIdAndInsertsAssignedUsersIntoTaskUser() {
        Task subtask = newTask(1, 4);
        subtask.setUserIds(List.of(2));

        int createdSubtaskId = taskRepository.save(subtask);
        taskRepository.saveTaskUsers(createdSubtaskId, subtask.getUserIds());

        Integer parentId = jdbcTemplate.queryForObject(
                "SELECT parent_task_id FROM task WHERE id = ?",
                Integer.class,
                createdSubtaskId
        );
        assertEquals(1, parentId);

        List<Integer> savedUserIds = jdbcTemplate.queryForList(
                "SELECT user_id FROM task_user WHERE task_id = ?",
                Integer.class,
                createdSubtaskId
        );
        assertEquals(List.of(2), savedUserIds);
    }

    // ---------- findBySubProjectId ----------

    /**
     * The design subproject → its two tasks from h2init.sql, in order, with all fields.
     * parentTaskId must be null, not 0: this is what catches getInt on a column that may be NULL.
     */
    @Test
    void findBySubProjectId_existingSubProject_returnsOrderedTasks() {
        // Arrange: h2init.sql gives the design subproject two tasks

        // Act
        List<Task> result = taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID);

        // Assert
        assertEquals(2, result.size());

        Task first = result.getFirst();
        assertEquals(1, first.getId());
        assertEquals(DESIGN_SUBPROJECT_ID, first.getSubProjectId());
        assertNull(first.getParentTaskId());
        assertEquals(SKETCH_TASK_NAME, first.getName());
        assertNull(first.getDescription());
        assertEquals(16, first.getHours());
        assertEquals(LocalDate.of(2027, 3, 10), first.getDeadline());
        assertEquals(SubProjectStatus.NOT_STARTED, first.getStatus());   // the column default

        Task second = result.get(1);
        assertEquals(2, second.getId());
        assertEquals(USER_TEST_TASK_NAME, second.getName());
        assertEquals(8, second.getHours());
        assertEquals(LocalDate.of(2027, 3, 20), second.getDeadline());
    }

    /**
     * A subproject id that doesn't exist → an empty list.
     */
    @Test
    void findBySubProjectId_unknownSubProject_returnsEmptyList() {
        // Arrange: no subproject has id 9999

        // Act
        List<Task> result = taskRepository.findBySubProjectId(9999);

        // Assert
        assertTrue(result.isEmpty());
    }

    // ---------- findById ----------

    /**
     * Task 1 from h2init.sql → found, with its fields.
     */
    @Test
    void findById_existingTask_returnsTask() {
        // Arrange: h2init.sql has task 1, "Skitser af checkout-flow"

        // Act
        Optional<Task> result = taskRepository.findById(1);

        // Assert
        assertTrue(result.isPresent());
        Task task = result.get();
        assertEquals(1, task.getId());
        assertEquals(DESIGN_SUBPROJECT_ID, task.getSubProjectId());
        assertNull(task.getParentTaskId());
        assertEquals(SKETCH_TASK_NAME, task.getName());
        assertEquals(16, task.getHours());
        assertEquals(LocalDate.of(2027, 3, 10), task.getDeadline());
    }

    /**
     * A task id that doesn't exist → an empty Optional, not null and not an exception.
     */
    @Test
    void findById_unknownTask_returnsEmpty() {
        // Arrange: no task has id 9999

        // Act
        Optional<Task> result = taskRepository.findById(9999);

        // Assert
        assertTrue(result.isEmpty());
    }

    /**
     * A saved subtask → found by its id, with parentTaskId read back as the parent's id.
     */
    @Test
    void findById_subtask_returnsParentTaskId() {
        // Arrange
        int subtaskId = taskRepository.save(newTask(1, 4));

        // Act
        Task subtask = taskRepository.findById(subtaskId).orElseThrow();

        // Assert
        assertEquals(1, subtask.getParentTaskId());
    }

    // ---------- findByParentTaskId ----------

    /**
     * Task 1 gets two subtasks and task 2 one → task 1 returns only its own two, earliest deadline first.
     */
    @Test
    void findByParentTaskId_taskWithSubtasks_returnsOnlyItsSubtasksInOrder() {
        // Arrange: saved with the latest deadline first, to show the query sorts
        Task later = newTask(1, 6);
        later.setDeadline(LocalDate.of(2027, 3, 9));
        Task earlier = newTask(1, 2);
        earlier.setDeadline(LocalDate.of(2027, 3, 5));
        int laterId = taskRepository.save(later);
        int earlierId = taskRepository.save(earlier);
        taskRepository.save(newTask(2, 3));   // belongs to task 2, must not be returned

        // Act
        List<Task> result = taskRepository.findByParentTaskId(1);

        // Assert
        assertEquals(2, result.size());
        assertEquals(earlierId, result.get(0).getId());
        assertEquals(laterId, result.get(1).getId());
        assertEquals(1, result.get(0).getParentTaskId());
    }

    /**
     * A task with no subtasks → an empty list.
     */
    @Test
    void findByParentTaskId_taskWithoutSubtasks_returnsEmptyList() {
        // Arrange: task 2 has no subtasks in h2init.sql

        // Act
        List<Task> result = taskRepository.findByParentTaskId(2);

        // Assert
        assertTrue(result.isEmpty());
    }

    // ---------- save ----------

    /**
     * Saves a task → gets a new id (from 100) back, the id is set on the object, and the row is stored with parent_task_id NULL.
     */
    @Test
    void save_newTask_generatesIdAndStoresRow() {
        // Arrange
        Task task = newTask(null, 12);

        // Act
        int generatedId = taskRepository.save(task);

        // Assert: h2init.sql restarts the ids at 100, so a new row gets 100 or more
        assertTrue(generatedId >= 100);
        assertEquals(generatedId, task.getId());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM task WHERE id = ? AND name = ? AND hours = ? AND parent_task_id IS NULL",
                Integer.class,
                generatedId,
                NEW_TASK_NAME,
                12
        );
        assertEquals(1, count);
    }

    /**
     * Saves a subtask of task 1 → parent_task_id is stored and read back as 1.
     */
    @Test
    void save_newSubtask_storesParentTaskId() {
        // Arrange: a subtask of "Skitser af checkout-flow"
        Task subtask = newTask(1, 4);

        // Act
        int generatedId = taskRepository.save(subtask);

        // Assert
        Integer parentTaskId = jdbcTemplate.queryForObject(
                "SELECT parent_task_id FROM task WHERE id = ?", Integer.class, generatedId);
        assertEquals(1, parentTaskId);
    }

    // ---------- update ----------

    /**
     * Updates one subtask → its five fields change, its subproject, its parent and the parent task's name do not.
     */
    @Test
    void update_existingSubtask_changesOnlyThatSubtask() {
        // Arrange: a subtask of "Skitser af checkout-flow"
        int id = taskRepository.save(newTask(1, 4));
        Task subtask = taskRepository.findById(id).orElseThrow();
        subtask.setName("Nyt navn");
        subtask.setDescription("Ny beskrivelse");
        subtask.setHours(12);
        subtask.setDeadline(LocalDate.of(2027, 3, 8));
        subtask.setStatus(SubProjectStatus.DONE);

        // Act
        taskRepository.update(subtask);

        // Assert
        Task updated = taskRepository.findById(id).orElseThrow();
        assertEquals("Nyt navn", updated.getName());
        assertEquals("Ny beskrivelse", updated.getDescription());
        assertEquals(12, updated.getHours());
        assertEquals(LocalDate.of(2027, 3, 8), updated.getDeadline());
        assertEquals(SubProjectStatus.DONE, updated.getStatus());
        assertEquals(DESIGN_SUBPROJECT_ID, updated.getSubProjectId());
        assertEquals(1, updated.getParentTaskId());

        Task parent = taskRepository.findById(1).orElseThrow();
        assertEquals(SKETCH_TASK_NAME, parent.getName());
    }

    // ---------- database rules ----------

    /**
     * Negative hours → rejected by the CHECK constraint, even if the service is bypassed.
     */
    @Test
    void save_negativeHours_isRejectedByCheckConstraint() {
        // Arrange: the service rejects this first; this is the database as the last line of defence
        Task task = newTask(null, -1);

        // Act + Assert
        assertThrows(DataIntegrityViolationException.class, () -> taskRepository.save(task));
    }

    /**
     * Deleting a subproject → its tasks are deleted with it (ON DELETE CASCADE).
     */
    @Test
    void deleteSubProject_deletesItsTasks() {
        // Arrange: the design subproject has two tasks

        // Act
        jdbcTemplate.update("DELETE FROM sub_project WHERE id = ?", DESIGN_SUBPROJECT_ID);

        // Assert
        assertTrue(taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID).isEmpty());
    }

    /**
     * Deleting a task → its subtasks are deleted with it (ON DELETE CASCADE on the self-reference).
     */
    @Test
    void deleteTask_deletesItsSubtasks() {
        // Arrange: give task 1 a subtask
        int subtaskId = taskRepository.save(newTask(1, 4));

        // Act
        jdbcTemplate.update("DELETE FROM task WHERE id = ?", 1);

        // Assert
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM task WHERE id = ?", Integer.class, subtaskId);
        assertEquals(0, count);
    }
}
