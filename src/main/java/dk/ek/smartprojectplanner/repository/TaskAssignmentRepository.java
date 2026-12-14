package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Task;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SQL for the task_user table: which employees are assigned to which tasks.
 * Kept apart from TaskRepository, so reading a task never loads its assignees unless a page asks for them.
 */
@Repository
public class TaskAssignmentRepository {

    private static final String DELETE_BY_TASK_ID =
            "DELETE FROM task_user WHERE task_id = ?";
    private static final String INSERT =
            "INSERT INTO task_user (task_id, user_id) VALUES (?, ?)";
    // %s becomes one ? per task id; the ids are still bound as parameters, never written into the SQL
    private static final String SELECT_ASSIGNEES =
            "SELECT tu.task_id, u.id, u.name, u.email, u.role, u.weekly_hours "
                    + "FROM task_user tu JOIN app_user u ON u.id = tu.user_id "
                    + "WHERE tu.task_id IN (%s) ORDER BY u.name, u.id";
    // The other direction: the tasks each user is assigned to, finished ones included, earliest deadline first
    private static final String SELECT_TASKS_BY_USER =
            "SELECT tu.user_id, t.id, t.sub_project_id, t.parent_task_id, t.name, t.description, t.hours, "
                    + "t.deadline, t.status, t.competence_id "
                    + "FROM task_user tu JOIN task t ON t.id = tu.task_id "
                    + "WHERE tu.user_id IN (%s) ORDER BY t.deadline, t.id";

    private final JdbcTemplate jdbcTemplate;

    public TaskAssignmentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Replaces who is assigned to a task: removes everyone, then adds the given users.
     * The two steps must run in one transaction, which the service provides.
     *
     * @param taskId  the task's id
     * @param userIds the users to assign, without duplicates; an empty list removes everyone
     */
    public void replaceAssignees(int taskId, List<Integer> userIds) {
        jdbcTemplate.update(DELETE_BY_TASK_ID, taskId);
        if (userIds.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(INSERT, userIds, userIds.size(), (ps, userId) -> {
            ps.setInt(1, taskId);
            ps.setInt(2, userId);
        });
    }

    /**
     * Finds the assignees of several tasks in one query, sorted by name.
     *
     * @param taskIds the tasks' ids
     * @return each task's assignees by task id; a task with no assignees is not in the map
     */
    public Map<Integer, List<EmployeeSummary>> findAssignees(List<Integer> taskIds) {
        Map<Integer, List<EmployeeSummary>> assigneesByTaskId = new HashMap<>();
        if (taskIds.isEmpty()) {
            return assigneesByTaskId;   // "IN ()" is not valid SQL
        }

        String placeholders = String.join(", ", Collections.nCopies(taskIds.size(), "?"));
        jdbcTemplate.query(String.format(SELECT_ASSIGNEES, placeholders), rs -> {
            int taskId = rs.getInt("task_id");
            EmployeeSummary assignee = UserRepository.SUMMARY_MAPPER.mapRow(rs, 0);
            assigneesByTaskId.computeIfAbsent(taskId, id -> new ArrayList<>()).add(assignee);
        }, taskIds.toArray());
        return assigneesByTaskId;
    }

    /**
     * Finds the tasks and subtasks several users are assigned to, in one query, for the Medarbejdere page.
     * Finished tasks are included: the page counts only the active ones, but the delete dialog lists them all.
     *
     * @param userIds the users' ids
     * @return each user's tasks by user id, earliest deadline first; a user with no tasks is not in the map
     */
    public Map<Integer, List<Task>> findTasksByUserIds(List<Integer> userIds) {
        Map<Integer, List<Task>> tasksByUserId = new HashMap<>();
        if (userIds.isEmpty()) {
            return tasksByUserId;   // "IN ()" is not valid SQL
        }

        String placeholders = String.join(", ", Collections.nCopies(userIds.size(), "?"));
        jdbcTemplate.query(String.format(SELECT_TASKS_BY_USER, placeholders), rs -> {
            int userId = rs.getInt("user_id");
            Task task = TaskRepository.TASK_MAPPER.mapRow(rs, 0);
            tasksByUserId.computeIfAbsent(userId, id -> new ArrayList<>()).add(task);
        }, userIds.toArray());
        return tasksByUserId;
    }
}