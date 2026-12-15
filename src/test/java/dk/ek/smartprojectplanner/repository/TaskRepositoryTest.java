package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.WorkStatus;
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

    /** Competence ids from h2init.sql (US15): task 1 requires UX-design, task 2 requires none. */
    private static final int UX_DESIGN_ID = 2;
    private static final int FRONTEND_ID = 3;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** A new task in the design subproject, with a deadline inside its period. */
    private Task newTask(Integer parentTaskId, int hours) {
        return new Task(null, DESIGN_SUBPROJECT_ID, parentTaskId, NEW_TASK_NAME, "Kurv og betaling",
                hours, LocalDate.of(2027, 3, 15), WorkStatus.NOT_STARTED);
    }

    // ---------- findByProjectId (F10) ----------

    /** The project → its tasks and subtasks from both subprojects in one list, earliest deadline first. */
    @Test
    void findByProjectId_tasksInSeveralSubProjects_returnsAllOrderedByDeadline() {
        // Arrange: a subtask under task 1 (15.03) and a task in the second subproject (01.04), next to h2init.sql's two
        int subtaskId = taskRepository.save(newTask(1, 4));
        int otherId = taskRepository.save(new Task(null, 2, null, NEW_TASK_NAME, null, 6,
                LocalDate.of(2027, 4, 1), WorkStatus.NOT_STARTED));

        // Act
        List<Task> result = taskRepository.findByProjectId(PROJECT_ID);

        // Assert: task 1 (10.03), the subtask (15.03), task 2 (20.03), the other subproject's task (01.04)
        assertEquals(List.of(1, subtaskId, 2, otherId), result.stream().map(Task::getId).toList());
        assertEquals(1, result.get(1).getParentTaskId());
    }

    /** A project without tasks, or an unknown id → an empty list. */
    @Test
    void findByProjectId_unknownProject_returnsEmptyList() {
        // Act
        List<Task> result = taskRepository.findByProjectId(9999);

        // Assert
        assertTrue(result.isEmpty());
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
        assertEquals(WorkStatus.NOT_STARTED, first.getStatus());   // the column default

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
     * Saves a task → gets a new id (from 100) back, and the row is stored with parent_task_id NULL.
     */
    @Test
    void save_newTask_generatesIdAndStoresRow() {
        // Arrange
        Task task = newTask(null, 12);

        // Act
        int generatedId = taskRepository.save(task);

        // Assert: h2init.sql restarts the ids at 100, so a new row gets 100 or more
        assertTrue(generatedId >= 100);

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
        subtask.setStatus(WorkStatus.DONE);

        // Act
        taskRepository.update(subtask);

        // Assert
        Task updated = taskRepository.findById(id).orElseThrow();
        assertEquals("Nyt navn", updated.getName());
        assertEquals("Ny beskrivelse", updated.getDescription());
        assertEquals(12, updated.getHours());
        assertEquals(LocalDate.of(2027, 3, 8), updated.getDeadline());
        assertEquals(WorkStatus.DONE, updated.getStatus());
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

    // ---------- deleteById ----------

    /** Counts rows straight in the database, so the delete tests don't depend on the other repositories. */
    private int count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }

    /**
     * Deletes task 1 → its subtask and its assignment are gone too (US8), task 2 in the same subproject stays.
     */
    @Test
    void deleteById_task_deletesItsSubtasksAndAssignments() {
        // Arrange: h2init.sql has Mads on task 1; give task 1 a subtask
        int subtaskId = taskRepository.save(newTask(1, 4));
        assertEquals(1, count("SELECT COUNT(*) FROM task_user WHERE task_id = ?", 1));

        // Act
        taskRepository.deleteById(1);

        // Assert
        assertTrue(taskRepository.findById(1).isEmpty());
        assertTrue(taskRepository.findById(subtaskId).isEmpty());
        assertEquals(0, count("SELECT COUNT(*) FROM task_user WHERE task_id = ?", 1));
        assertTrue(taskRepository.findById(2).isPresent());
    }

    /**
     * Deletes a subtask → only the subtask goes; its parent task stays.
     */
    @Test
    void deleteById_subtask_leavesItsParent() {
        // Arrange
        int subtaskId = taskRepository.save(newTask(1, 4));

        // Act
        taskRepository.deleteById(subtaskId);

        // Assert
        assertTrue(taskRepository.findById(subtaskId).isEmpty());
        assertTrue(taskRepository.findById(1).isPresent());
    }

    /**
     * An id no task has → nothing is deleted and no exception; that is why the service checks first.
     */
    @Test
    void deleteById_unknownId_deletesNothing() {
        // Act + Assert
        assertDoesNotThrow(() -> taskRepository.deleteById(9999));
        assertEquals(2, taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID).size());
    }

    // ---------- required competence (US15) ----------

    /** Saves a task with a competence → competence_id is stored and read back. */
    @Test
    void save_taskWithCompetence_storesCompetenceId() {
        // Arrange
        Task task = newTask(null, 12);
        task.setCompetenceId(FRONTEND_ID);

        // Act
        int id = taskRepository.save(task);

        // Assert
        assertEquals(FRONTEND_ID, taskRepository.findById(id).orElseThrow().getCompetenceId());
    }

    /** Saves a task without a competence → competence_id is NULL, and read back as null, not 0. */
    @Test
    void save_taskWithoutCompetence_storesNull() {
        // Arrange
        Task task = newTask(null, 12);

        // Act
        int id = taskRepository.save(task);

        // Assert
        assertEquals(1, count("SELECT COUNT(*) FROM task WHERE id = ? AND competence_id IS NULL", id));
        assertNull(taskRepository.findById(id).orElseThrow().getCompetenceId());
    }

    /** Reads the tasks from h2init.sql → task 1 requires UX-design, task 2 requires none. */
    @Test
    void findById_tasksFromH2init_readCompetenceId() {
        // Arrange: h2init.sql gives task 1 UX-design and task 2 nothing

        // Act
        Task withCompetence = taskRepository.findById(1).orElseThrow();
        Task withoutCompetence = taskRepository.findById(2).orElseThrow();

        // Assert
        assertEquals(UX_DESIGN_ID, withCompetence.getCompetenceId());
        assertNull(withoutCompetence.getCompetenceId());
    }

    /** Updates task 1 with another competence → the new one is stored. */
    @Test
    void update_otherCompetence_changesIt() {
        // Arrange: task 1 requires UX-design
        Task task = taskRepository.findById(1).orElseThrow();
        task.setCompetenceId(FRONTEND_ID);

        // Act
        taskRepository.update(task);

        // Assert
        assertEquals(FRONTEND_ID, taskRepository.findById(1).orElseThrow().getCompetenceId());
    }

    /** Updates task 1 with no competence → it no longer requires one. */
    @Test
    void update_nullCompetence_clearsIt() {
        // Arrange: task 1 requires UX-design
        Task task = taskRepository.findById(1).orElseThrow();
        task.setCompetenceId(null);

        // Act
        taskRepository.update(task);

        // Assert
        assertNull(taskRepository.findById(1).orElseThrow().getCompetenceId());
    }

    /** Deletes UX-design from the list → task 1 stays but requires nothing (ON DELETE SET NULL). */
    @Test
    void deleteCompetence_keepsTaskAndClearsCompetenceId() {
        // Arrange: task 1 requires UX-design

        // Act
        jdbcTemplate.update("DELETE FROM competence WHERE id = ?", UX_DESIGN_ID);

        // Assert
        Task task = taskRepository.findById(1).orElseThrow();
        assertEquals(SKETCH_TASK_NAME, task.getName());
        assertNull(task.getCompetenceId());
    }

    // ---------- findOpenWork (US16) ----------

    /** The ids of the open work, in the order it came. */
    private List<Integer> openWorkIds() {
        return taskRepository.findOpenWork().stream().map(work -> work.getTask().getId()).toList();
    }

    /**
     * h2init.sql's two tasks have no subtasks and aren't "Færdig" → both, with the design subproject's start,
     * the project's id and name, and task 1's competence name (task 2 requires none).
     */
    @Test
    void findOpenWork_tasksWithoutSubtasks_areIncludedWithSubProjectStart() {
        // Act
        List<OpenTask> work = taskRepository.findOpenWork();

        // Assert
        assertEquals(List.of(1, 2), work.stream().map(w -> w.getTask().getId()).toList());
        assertEquals(LocalDate.of(2027, 3, 1), work.getFirst().getSubProjectStart());
        assertEquals(UX_DESIGN_ID, work.getFirst().getTask().getCompetenceId());
        assertEquals(PROJECT_ID, work.getFirst().getProjectId());
        assertEquals(PROJECT_NAME, work.getFirst().getProjectName());
        assertEquals("UX-design", work.getFirst().getCompetenceName());
        assertNull(work.get(1).getCompetenceName());
    }

    /**
     * Task 1 gets an open and a finished subtask → task 1 is left out (its hours are its subtasks'),
     * the open subtask is in, and the finished one is not.
     */
    @Test
    void findOpenWork_taskWithSubtasks_countsOnlyOpenSubtasks() {
        // Arrange
        int openSubtask = taskRepository.save(newTask(1, 4));
        int doneSubtask = taskRepository.save(newTask(1, 2));
        jdbcTemplate.update("UPDATE task SET status = 'DONE' WHERE id = ?", doneSubtask);

        // Act
        List<Integer> ids = openWorkIds();

        // Assert
        assertFalse(ids.contains(1));
        assertTrue(ids.contains(openSubtask));
        assertFalse(ids.contains(doneSubtask));
        assertTrue(ids.contains(2));
    }
}