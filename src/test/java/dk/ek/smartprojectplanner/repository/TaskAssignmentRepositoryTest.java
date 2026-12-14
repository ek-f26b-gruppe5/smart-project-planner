package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;
import java.util.Map;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for TaskAssignmentRepository against H2; h2init.sql resets the data before each test.
 * In h2init.sql, Mads (employee) is assigned to task 1, and task 2 has no assignees.
 */
@JdbcTest
@ActiveProfiles("test")
@Import(TaskAssignmentRepository.class)
@Sql(scripts = "/h2init.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class TaskAssignmentRepositoryTest {

    private static final int SKETCH_TASK_ID = 1;      // "Skitser af checkout-flow", Mads assigned
    private static final int USER_TEST_TASK_ID = 2;   // "Brugertest af prototype", nobody assigned

    @Autowired
    private TaskAssignmentRepository taskAssignmentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** The user ids assigned to the task, read straight from task_user so the test doesn't depend on findAssignees. */
    private List<Integer> assignedUserIds(int taskId) {
        return jdbcTemplate.queryForList(
                "SELECT user_id FROM task_user WHERE task_id = ? ORDER BY user_id", Integer.class, taskId);
    }

    // ---------- findAssignees ----------

    /**
     * A task with an assignee → that employee's id, name and role.
     */
    @Test
    void findAssignees_taskWithAssignee_returnsEmployee() {
        // Act
        Map<Integer, List<EmployeeSummary>> assignees = taskAssignmentRepository.findAssignees(List.of(SKETCH_TASK_ID));

        // Assert
        List<EmployeeSummary> forTask = assignees.get(SKETCH_TASK_ID);
        assertEquals(1, forTask.size());
        assertEquals(EMPLOYEE_ID, forTask.get(0).getId());
        assertEquals(EMPLOYEE_NAME, forTask.get(0).getName());
        assertEquals(Role.EMPLOYEE, forTask.get(0).getRole());
    }

    /**
     * A task with no assignees → not in the map at all.
     */
    @Test
    void findAssignees_taskWithoutAssignees_isMissingFromMap() {
        // Act
        Map<Integer, List<EmployeeSummary>> assignees = taskAssignmentRepository.findAssignees(List.of(USER_TEST_TASK_ID));

        // Assert
        assertFalse(assignees.containsKey(USER_TEST_TASK_ID));
    }

    /**
     * Several tasks in one call → each task gets only its own assignees.
     */
    @Test
    void findAssignees_severalTasks_groupsByTask() {
        // Arrange: Lea on task 2, so both tasks have someone
        taskAssignmentRepository.replaceAssignees(USER_TEST_TASK_ID, List.of(MANAGER_ID));

        // Act
        Map<Integer, List<EmployeeSummary>> assignees =
                taskAssignmentRepository.findAssignees(List.of(SKETCH_TASK_ID, USER_TEST_TASK_ID));

        // Assert
        assertEquals(List.of(EMPLOYEE_NAME), assignees.get(SKETCH_TASK_ID).stream().map(EmployeeSummary::getName).toList());
        assertEquals(List.of(MANAGER_NAME), assignees.get(USER_TEST_TASK_ID).stream().map(EmployeeSummary::getName).toList());
    }

    /**
     * Several assignees on one task → sorted by name ("Lea Leder" before "Mads Medarbejder").
     */
    @Test
    void findAssignees_severalAssignees_sortedByName() {
        // Arrange: the repository doesn't check roles, so Lea can be used as a second name here
        taskAssignmentRepository.replaceAssignees(SKETCH_TASK_ID, List.of(EMPLOYEE_ID, MANAGER_ID));

        // Act
        Map<Integer, List<EmployeeSummary>> assignees = taskAssignmentRepository.findAssignees(List.of(SKETCH_TASK_ID));

        // Assert
        assertEquals(List.of(MANAGER_NAME, EMPLOYEE_NAME),
                assignees.get(SKETCH_TASK_ID).stream().map(EmployeeSummary::getName).toList());
    }

    /**
     * No task ids → an empty map, and no "IN ()" query that would fail.
     */
    @Test
    void findAssignees_noTaskIds_returnsEmptyMap() {
        // Act
        Map<Integer, List<EmployeeSummary>> assignees = taskAssignmentRepository.findAssignees(List.of());

        // Assert
        assertTrue(assignees.isEmpty());
    }

    // ---------- replaceAssignees ----------

    /**
     * A new set → the old assignee is gone and only the new one is left.
     */
    @Test
    void replaceAssignees_newSet_replacesOldOne() {
        // Act
        taskAssignmentRepository.replaceAssignees(SKETCH_TASK_ID, List.of(MANAGER_ID));

        // Assert
        assertEquals(List.of(MANAGER_ID), assignedUserIds(SKETCH_TASK_ID));
    }

    /**
     * An empty list → everyone is removed from the task.
     */
    @Test
    void replaceAssignees_emptyList_removesEveryone() {
        // Act
        taskAssignmentRepository.replaceAssignees(SKETCH_TASK_ID, List.of());

        // Assert
        assertEquals(List.of(), assignedUserIds(SKETCH_TASK_ID));
    }

    /**
     * Saving the same assignee again → no primary key error, and still one row.
     */
    @Test
    void replaceAssignees_sameAssigneeAgain_keepsOneRow() {
        // Act
        taskAssignmentRepository.replaceAssignees(SKETCH_TASK_ID, List.of(EMPLOYEE_ID));

        // Assert
        assertEquals(List.of(EMPLOYEE_ID), assignedUserIds(SKETCH_TASK_ID));
    }

    /**
     * Changing one task → the other task's assignees are left alone.
     */
    @Test
    void replaceAssignees_oneTask_leavesOtherTasksAlone() {
        // Arrange
        taskAssignmentRepository.replaceAssignees(USER_TEST_TASK_ID, List.of(MANAGER_ID));

        // Act
        taskAssignmentRepository.replaceAssignees(SKETCH_TASK_ID, List.of());

        // Assert
        assertEquals(List.of(MANAGER_ID), assignedUserIds(USER_TEST_TASK_ID));
    }

    /** US16: the assignees' query selects weekly_hours too, which the shared mapper now reads. */
    @Test
    void findAssignees_readsWeeklyHours() {
        // Arrange: Mads works 30 hours a week
        jdbcTemplate.update("UPDATE app_user SET weekly_hours = 30 WHERE id = ?", EMPLOYEE_ID);

        // Act
        List<EmployeeSummary> assignees = taskAssignmentRepository.findAssignees(List.of(SKETCH_TASK_ID)).get(SKETCH_TASK_ID);

        // Assert
        assertEquals(30, assignees.get(0).getWeeklyHours());
    }

    // ---------- findTasksByUserIds (Medarbejdere page) ----------

    /** Assigns a user to a task straight in task_user, so the tests don't depend on replaceAssignees. */
    private void assign(int taskId, int userId) {
        jdbcTemplate.update("INSERT INTO task_user (task_id, user_id) VALUES (?, ?)", taskId, userId);
    }

    /** The ids of the tasks, in the order they came. */
    private List<Integer> ids(List<Task> tasks) {
        return tasks.stream().map(Task::getId).toList();
    }

    /** Mads is assigned to task 1 → that task, with its name, deadline and status. */
    @Test
    void findTasksByUserIds_employeeWithTask_returnsIt() {
        // Act
        Map<Integer, List<Task>> tasks = taskAssignmentRepository.findTasksByUserIds(List.of(EMPLOYEE_ID));

        // Assert
        List<Task> madsTasks = tasks.get(EMPLOYEE_ID);
        assertEquals(List.of(SKETCH_TASK_ID), ids(madsTasks));
        assertEquals(SKETCH_TASK_NAME, madsTasks.get(0).getName());
        assertEquals(SubProjectStatus.NOT_STARTED, madsTasks.get(0).getStatus());
    }

    /** Mads on task 1 and Lea on task 2, asked for together → each user gets only their own task. */
    @Test
    void findTasksByUserIds_severalUsers_groupsByUser() {
        // Arrange
        assign(USER_TEST_TASK_ID, MANAGER_ID);

        // Act
        Map<Integer, List<Task>> tasks = taskAssignmentRepository.findTasksByUserIds(List.of(EMPLOYEE_ID, MANAGER_ID));

        // Assert
        assertEquals(List.of(SKETCH_TASK_ID), ids(tasks.get(EMPLOYEE_ID)));
        assertEquals(List.of(USER_TEST_TASK_ID), ids(tasks.get(MANAGER_ID)));
    }

    /** A finished task is included with its status, because the delete dialog lists every assignment. */
    @Test
    void findTasksByUserIds_doneTask_isIncluded() {
        // Arrange: Mads is also on task 2, which is finished
        assign(USER_TEST_TASK_ID, EMPLOYEE_ID);
        jdbcTemplate.update("UPDATE task SET status = 'DONE' WHERE id = ?", USER_TEST_TASK_ID);

        // Act
        List<Task> madsTasks = taskAssignmentRepository.findTasksByUserIds(List.of(EMPLOYEE_ID)).get(EMPLOYEE_ID);

        // Assert
        assertEquals(2, madsTasks.size());
        assertEquals(SubProjectStatus.DONE, madsTasks.get(1).getStatus());
    }

    /** Task 2 gets an earlier deadline than task 1 → it comes first. */
    @Test
    void findTasksByUserIds_severalTasks_earliestDeadlineFirst() {
        // Arrange: task 1 is due 10.03; task 2 is moved to 05.03
        assign(USER_TEST_TASK_ID, EMPLOYEE_ID);
        jdbcTemplate.update("UPDATE task SET deadline = '2027-03-05' WHERE id = ?", USER_TEST_TASK_ID);

        // Act
        List<Task> madsTasks = taskAssignmentRepository.findTasksByUserIds(List.of(EMPLOYEE_ID)).get(EMPLOYEE_ID);

        // Assert
        assertEquals(List.of(USER_TEST_TASK_ID, SKETCH_TASK_ID), ids(madsTasks));
    }

    /** Lea isn't assigned to anything → she is not in the map. */
    @Test
    void findTasksByUserIds_userWithoutTasks_isMissingFromMap() {
        // Act
        Map<Integer, List<Task>> tasks = taskAssignmentRepository.findTasksByUserIds(List.of(MANAGER_ID));

        // Assert
        assertFalse(tasks.containsKey(MANAGER_ID));
    }

    /** No user ids → an empty map, and no "IN ()" query that would fail. */
    @Test
    void findTasksByUserIds_noUserIds_returnsEmptyMap() {
        // Act
        Map<Integer, List<Task>> tasks = taskAssignmentRepository.findTasksByUserIds(List.of());

        // Assert
        assertTrue(tasks.isEmpty());
    }
}