package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.EmployeeSummary;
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
            "SELECT tu.task_id, u.id, u.name, u.email, u.role "
                    + "FROM task_user tu JOIN app_user u ON u.id = tu.user_id "
                    + "WHERE tu.task_id IN (%s) ORDER BY u.name, u.id";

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
}