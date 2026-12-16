package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.Project;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQL for the project table.
 */
@Repository
public class ProjectRepository {

    private static final String INSERT =
            "INSERT INTO project (manager_id, name, description, start_date, deadline) VALUES (?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE project SET name = ?, description = ?, start_date = ?, deadline = ? WHERE id = ?";

    private static final String DELETE =
            "DELETE FROM project WHERE id = ?";

    private static final String SELECT_BY_MANAGER =
            "SELECT id, manager_id, name, description, start_date, deadline FROM project "
                    + "WHERE manager_id = ? ORDER BY deadline, id";

    // "Mine projekter" for an employee: every project where they are assigned to a task or subtask
    private static final String SELECT_BY_ASSIGNEE =
            "SELECT DISTINCT p.id, p.manager_id, p.name, p.description, p.start_date, p.deadline FROM project p "
                    + "JOIN sub_project sp ON sp.project_id = p.id "
                    + "JOIN task t ON t.sub_project_id = sp.id "
                    + "JOIN task_user tu ON tu.task_id = t.id "
                    + "WHERE tu.user_id = ? ORDER BY p.deadline, p.id";

    private static final String SELECT_BY_ID =
            "SELECT id, manager_id, name, description, start_date, deadline FROM project WHERE id = ?";


    private static final RowMapper<Project> PROJECT_MAPPER = (rs, rowNum) -> new Project(
            rs.getInt("id"),
            rs.getInt("manager_id"),
            rs.getString("name"),
            rs.getString("description"),
            rs.getObject("start_date", LocalDate.class),
            rs.getObject("deadline", LocalDate.class));

    private final JdbcTemplate jdbcTemplate;

    public ProjectRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Saves a new project.
     *
     * @param project the project to save; its id is ignored
     * @return the id the database gave the new project
     */
    public int save(Project project) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(INSERT, new String[]{"id"});
            ps.setInt(1, project.getManagerId());
            ps.setString(2, project.getName());
            ps.setString(3, project.getDescription());
            ps.setDate(4, Date.valueOf(project.getStartDate()));
            ps.setDate(5, Date.valueOf(project.getDeadline()));
            return ps;
        }, keyHolder);
        return Objects.requireNonNull(keyHolder.getKey(), "No id returned").intValue();
    }

    /**
     * Updates a project's name, description, start date and deadline.
     * The manager is never changed.
     *
     * @param project the project with its new values; its id decides which project is updated
     */
    public void update(Project project) {
        jdbcTemplate.update(UPDATE, project.getName(), project.getDescription(), project.getStartDate(),
                project.getDeadline(), project.getId());
    }

    /**
     * Deletes a project. Its subprojects, tasks, subtasks and assignments are deleted with it,
     * because the foreign keys in schema.sql use ON DELETE CASCADE.
     * An id no project has deletes nothing and throws no exception, so the service checks that the project exists first.
     *
     * @param id the id of the project to delete
     */
    public void deleteById(int id) {
        jdbcTemplate.update(DELETE, id);
    }

    /**
     * Finds all projects managed by one user, earliest deadline first.
     *
     * @param managerId the logged-in user's id
     * @return the projects; an empty list if there are none
     */
    public List<Project> findByManagerId(int managerId) {
        return jdbcTemplate.query(SELECT_BY_MANAGER, PROJECT_MAPPER, managerId);
    }

    /**
     * Finds the projects an employee is assigned to tasks in, earliest deadline first. Each project once,
     * however many of its tasks the employee is on.
     *
     * @param userId the employee's id
     * @return the projects; an empty list if the employee isn't assigned to anything
     */
    public List<Project> findByAssignee(int userId) {
        return jdbcTemplate.query(SELECT_BY_ASSIGNEE, PROJECT_MAPPER, userId);
    }

    /**
     * Finds one project by its id.
     *
     * @param id the project's id
     * @return the project, or empty if no project has that id
     */
    public Optional<Project> findById(int id) {
        return jdbcTemplate.query(SELECT_BY_ID, PROJECT_MAPPER, id)
                .stream()
                .findFirst();
    }
}