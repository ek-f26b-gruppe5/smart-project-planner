package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;


import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.*;

/**
 * SQL for the task table. Tasks and subtasks share the table:
 * a row with parent_task_id NULL is a task, a row with parent_task_id set is a subtask.
 */
@Repository
public class TaskRepository {

    private static final String INSERT =
            "INSERT INTO task (sub_project_id, parent_task_id, name, description, hours, deadline, status) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE task SET name = ?, description = ?, hours = ?, deadline = ?, status = ? WHERE id = ?";

    private static final String SELECT_BY_SUB_PROJECT_ID =
            "SELECT id, sub_project_id, parent_task_id, name, description, hours, deadline, status FROM task "
                    + "WHERE sub_project_id = ? ORDER BY deadline, id";

    private static final String SELECT_BY_ID =
            "SELECT id, sub_project_id, parent_task_id, name, description, hours, deadline, status FROM task "
                    + "WHERE id = ?";

    private static final String SELECT_BY_PARENT_TASK_ID =
            "SELECT id, sub_project_id, parent_task_id, name, description, hours, deadline, status FROM task "
                    + "WHERE parent_task_id = ? ORDER BY deadline, id";

    private static final RowMapper<Task> TASK_MAPPER = (rs, rowNum) -> new Task(
            rs.getInt("id"),
            rs.getInt("sub_project_id"),
            rs.getObject("parent_task_id", Integer.class),   // may be NULL: getInt would turn it into 0
            rs.getString("name"),
            rs.getString("description"),
            rs.getInt("hours"),
            rs.getObject("deadline", LocalDate.class),
            SubProjectStatus.valueOf(rs.getString("status")));

    private final JdbcTemplate jdbcTemplate;

    /**
     * Creates the repository with the JdbcTemplate Spring provides.
     *
     * @param jdbcTemplate runs the SQL against the database
     */
    public TaskRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Saves a new task or subtask.
     *
     * @param task the task to save; its id is ignored and set to the new id afterwards
     * @return the id the database gave the new task
     * @throws IllegalStateException if the database returns no id
     */
    public int save(Task task) {
        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, task.getSubProjectId());
            ps.setObject(2, task.getParentTaskId());   // null for a task, an id for a subtask
            ps.setString(3, task.getName());
            ps.setString(4, task.getDescription());
            ps.setInt(5, task.getHours());
            ps.setDate(6, Date.valueOf(task.getDeadline()));
            ps.setString(7, task.getStatus() == null ? null : task.getStatus().name());
            return ps;
        }, keyHolder);

        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("No id returned");
        }
        task.setId(key.intValue());
        return key.intValue();
    }

    /**
     * Updates a task's or subtask's name, description, hours, deadline and status.
     * The subproject and parent task it belongs to are never changed.
     *
     * @param task the task with its new values; its id decides which task is updated
     */
    public void update(Task task) {
        jdbcTemplate.update(UPDATE, task.getName(), task.getDescription(), task.getHours(),
                task.getDeadline(), task.getStatus().name(), task.getId());
    }

    /**
     * Finds all tasks and subtasks in a subproject, earliest deadline first.
     *
     * @param subProjectId the subproject's id
     * @return the tasks; an empty list if there are none
     */
      public List<Task> findBySubProjectId(int subProjectId) {
        List<Task> tasks = jdbcTemplate.query(SELECT_BY_SUB_PROJECT_ID, TASK_MAPPER, subProjectId);
        attachUserIds(tasks);
        return tasks;
    }

    /**
     * Finds one task or subtask by its id.
     * Then fill out user id by calling findUserIdsByTaskId
     * @param id the task's id
     * @return the task, or an empty Optional if no task has that id
     */
    public Optional<Task> findById(int id) {
        Optional<Task> taskOpt = jdbcTemplate.query(SELECT_BY_ID, TASK_MAPPER, id)
                .stream()
                .findFirst();

        taskOpt.ifPresent(task -> task.setUserIds(findUserIdsByTaskId(task.getId())));

        return taskOpt;
    }

    /**
     * Find user id for a given task
     * @param taskId find user id for the task
     * @return list of user id
     */
    private List<Integer> findUserIdsByTaskId(int taskId) {
        String sql = "SELECT user_id FROM task_user WHERE task_id = ? ORDER BY user_id";
        return jdbcTemplate.queryForList(sql, Integer.class, taskId);
    }

    /**
     * Finds the subtasks of a task, earliest deadline first.
     *
     * @param parentTaskId the parent task's id
     * @return the subtasks; an empty list if the task has none
     */
    public List<Task> findByParentTaskId(int parentTaskId) {
        List<Task> tasks = jdbcTemplate.query(SELECT_BY_PARENT_TASK_ID, TASK_MAPPER, parentTaskId);
        attachUserIds(tasks);
        return tasks;
    }

    /**
     *
     * @param tasks add the task id and user id to task_user table
     */
    private void attachUserIds(List<Task> tasks) {
        if (tasks.isEmpty()) {
            return;
        }

        List<Integer> taskIds = tasks.stream()
                .map(Task::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        if (taskIds.isEmpty()) {
            return;
        }

        String placeholders = String.join(", ", Collections.nCopies(taskIds.size(), "?"));
        String sql = "SELECT task_id, user_id FROM task_user "
                + "WHERE task_id IN (" + placeholders + ") ORDER BY task_id, user_id";

        Map<Integer, List<Integer>> usersByTaskId = new HashMap<>();

        jdbcTemplate.query(sql, ps -> {
            for (int i = 0; i < taskIds.size(); i++) {
                ps.setInt(i + 1, taskIds.get(i));
            }
        }, rs -> {
            int taskId = rs.getInt("task_id");
            int userId = rs.getInt("user_id");
            usersByTaskId.computeIfAbsent(taskId, k -> new ArrayList<>()).add(userId);
        });

        for (Task task : tasks) {
            task.setUserIds(usersByTaskId.getOrDefault(task.getId(), List.of()));
        }
    }

    public void saveTaskUsers(int taskId, List<Integer> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }

        String sql = "INSERT INTO task_user (task_id, user_id) VALUES (?, ?)";

        jdbcTemplate.batchUpdate(sql, userIds, userIds.size(), (ps, userId) -> {
            ps.setInt(1, taskId);
            ps.setInt(2, userId);
        });
    }

}
