package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.Task;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQL for the task table. Tasks and subtasks share the table:
 * a row with parent_task_id NULL is a task, a row with parent_task_id set is a subtask.
 */
@Repository
public class TaskRepository {

    private static final String INSERT =
            "INSERT INTO task (sub_project_id, parent_task_id, name, description, hours, deadline, status, competence_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE task SET name = ?, description = ?, hours = ?, deadline = ?, status = ?, competence_id = ? "
                    + "WHERE id = ?";

    private static final String DELETE =
            "DELETE FROM task WHERE id = ?";

    private static final String SELECT_BY_SUB_PROJECT_ID =
            "SELECT id, sub_project_id, parent_task_id, name, description, hours, deadline, status, competence_id FROM task "
                    + "WHERE sub_project_id = ? ORDER BY deadline, id";

    // F10: all of a project's tasks and subtasks in one query; ProjectOverviewService groups them in Java
    private static final String SELECT_BY_PROJECT_ID =
            "SELECT t.id, t.sub_project_id, t.parent_task_id, t.name, t.description, t.hours, t.deadline, t.status, "
                    + "t.competence_id FROM task t JOIN sub_project sp ON sp.id = t.sub_project_id "
                    + "WHERE sp.project_id = ? ORDER BY t.deadline, t.id";

    private static final String SELECT_BY_ID =
            "SELECT id, sub_project_id, parent_task_id, name, description, hours, deadline, status, competence_id FROM task "
                    + "WHERE id = ?";

    private static final String SELECT_BY_PARENT_TASK_ID =
            "SELECT id, sub_project_id, parent_task_id, name, description, hours, deadline, status, competence_id FROM task "
                    + "WHERE parent_task_id = ? ORDER BY deadline, id";

    // US16: the open work. Tasks without subtasks and subtasks that aren't "Færdig", with their subproject's start,
    // and the project and competence names for the employee's "Min uge" (no extra query per row).
    // A task with subtasks is left out: its hours are its subtasks' sum, so it would be counted twice
    private static final String SELECT_OPEN_WORK =
            "SELECT t.id, t.sub_project_id, t.parent_task_id, t.name, t.description, t.hours, t.deadline, t.status, "
                    + "t.competence_id, sp.start_date AS sub_project_start, sp.project_id, p.name AS project_name, "
                    + "c.name AS competence_name "
                    + "FROM task t JOIN sub_project sp ON sp.id = t.sub_project_id "
                    + "JOIN project p ON p.id = sp.project_id "
                    + "LEFT JOIN competence c ON c.id = t.competence_id "
                    + "WHERE t.status <> 'DONE' "
                    + "AND NOT EXISTS (SELECT 1 FROM task s WHERE s.parent_task_id = t.id) "
                    + "ORDER BY t.deadline, t.id";

    // Package-visible, so TaskAssignmentRepository builds tasks the same way instead of having its own copy
    static final RowMapper<Task> TASK_MAPPER = (rs, rowNum) -> {
        Task task = new Task(
                rs.getInt("id"),
                rs.getInt("sub_project_id"),
                rs.getObject("parent_task_id", Integer.class),   // may be NULL: getInt would turn it into 0
                rs.getString("name"),
                rs.getString("description"),
                rs.getInt("hours"),
                rs.getObject("deadline", LocalDate.class),
                WorkStatus.valueOf(rs.getString("status")));
        task.setCompetenceId(rs.getObject("competence_id", Integer.class));   // NULL = requires none (US15)
        return task;
    };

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
     * @param task the task to save; its id is ignored
     * @return the id the database gave the new task
     */
    public int save(Task task) {
        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(INSERT, new String[]{"id"});
            ps.setInt(1, task.getSubProjectId());
            ps.setObject(2, task.getParentTaskId());   // null for a task, an id for a subtask
            ps.setString(3, task.getName());
            ps.setString(4, task.getDescription());
            ps.setInt(5, task.getHours());
            ps.setDate(6, Date.valueOf(task.getDeadline()));
            ps.setString(7, task.getStatus() == null ? null : task.getStatus().name());
            ps.setObject(8, task.getCompetenceId(), Types.INTEGER);   // null = requires no competence
            return ps;
        }, keyHolder);

        return Objects.requireNonNull(keyHolder.getKey(), "No id returned").intValue();
    }

    /**
     * Updates a task's or subtask's name, description, hours, deadline, status and required competence.
     * A null competence clears it.
     * The subproject and parent task it belongs to are never changed.
     *
     * @param task the task with its new values; its id decides which task is updated
     */
    public void update(Task task) {
        jdbcTemplate.update(UPDATE, task.getName(), task.getDescription(), task.getHours(),
                task.getDeadline(), task.getStatus().name(), task.getCompetenceId(), task.getId());
    }

    /**
     * Finds all tasks and subtasks in a project, across its subprojects, earliest deadline first (F10).
     *
     * @param projectId the project's id
     * @return the tasks and subtasks; an empty list if there are none
     */
    public List<Task> findByProjectId(int projectId) {
        return jdbcTemplate.query(SELECT_BY_PROJECT_ID, TASK_MAPPER, projectId);
    }

    /**
     * Finds all tasks and subtasks in a subproject, earliest deadline first.
     *
     * @param subProjectId the subproject's id
     * @return the tasks; an empty list if there are none
     */
    public List<Task> findBySubProjectId(int subProjectId) {
        return jdbcTemplate.query(SELECT_BY_SUB_PROJECT_ID, TASK_MAPPER, subProjectId);
    }

    /**
     * Finds one task or subtask by its id.
     *
     * @param id the task's id
     * @return the task, or an empty Optional if no task has that id
     */
    public Optional<Task> findById(int id) {
        return jdbcTemplate.query(SELECT_BY_ID, TASK_MAPPER, id)
                .stream()
                .findFirst();
    }

    /**
     * Deletes a task or subtask. A task's subtasks and the assignments of both are deleted with it,
     * because the foreign keys in schema.sql use ON DELETE CASCADE.
     * An id no task has deletes nothing and throws no exception, so the service checks that it exists first.
     *
     * @param id the id of the task or subtask to delete
     */
    public void deleteById(int id) {
        jdbcTemplate.update(DELETE, id);
    }

    /**
     * Finds the subtasks of a task, earliest deadline first.
     *
     * @param parentTaskId the parent task's id
     * @return the subtasks; an empty list if the task has none
     */
    public List<Task> findByParentTaskId(int parentTaskId) {
        return jdbcTemplate.query(SELECT_BY_PARENT_TASK_ID, TASK_MAPPER, parentTaskId);
    }

    /**
     * Finds all open work for the workload (US16), in one query: every task without subtasks and every subtask
     * that isn't "Færdig", with its subproject's start date, its project and its competence's name.
     * Earliest deadline first.
     *
     * @return the open work; an empty list if there is none
     */
    public List<OpenTask> findOpenWork() {
        return jdbcTemplate.query(SELECT_OPEN_WORK, (rs, rowNum) ->
                new OpenTask(TASK_MAPPER.mapRow(rs, rowNum), rs.getObject("sub_project_start", LocalDate.class),
                        rs.getInt("project_id"), rs.getString("project_name"), rs.getString("competence_name")));
    }
}