package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.RowMapper;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Doing all the repository work for SubProject */
@Repository
public class SubProjectRepository {

    private static final String INSERT =
            "INSERT INTO sub_project (project_id, name, status, start_date, deadline) VALUES (?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE sub_project SET name = ?, status = ?, start_date = ?, deadline = ? WHERE id = ?";

    private static final String DELETE =
            "DELETE FROM sub_project WHERE id = ?";

    private static final String SELECT_BY_PROJECT_ID =
            "SELECT id, project_id, name, status, start_date, deadline FROM sub_project "
                    + "WHERE project_id = ? ORDER BY deadline, id";

    private static final String SELECT_BY_ID =
            "SELECT id, project_id, name, status, start_date, deadline FROM sub_project WHERE id = ?";

    private static final RowMapper<SubProject> SUB_PROJECT_MAPPER = (rs, rowNum) -> new SubProject(
            rs.getInt("id"),
            rs.getInt("project_id"),
            rs.getString("name"),
            SubProjectStatus.valueOf(rs.getString("status")),
            rs.getObject("start_date", LocalDate.class),
            rs.getObject("deadline", LocalDate.class));


    private final JdbcTemplate jdbcTemplate;

    public SubProjectRepository(JdbcTemplate JdbcTemplate){
        this.jdbcTemplate = JdbcTemplate;
    }

    /**
     * Saves a new subproject.
     *
     * @param subProject the subproject to save; its id is ignored
     * @return the id the database gave the new subproject
     */
    public int save(SubProject subProject) {

        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, subProject.getProjectId());
            ps.setString(2, subProject.getName());
            ps.setString(3, subProject.getStatus() == null ? null : subProject.getStatus().name());
            ps.setDate(4, Date.valueOf(subProject.getStartDate()));
            ps.setDate(5, Date.valueOf(subProject.getDeadline()));
            return ps;
        }, keyHolder);

        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("No id returned");
        }
        subProject.setId(key.intValue());

        return key.intValue();
    }

    /**
     * Updates a subproject's name, status, start date and deadline.
     * The project it belongs to is never changed.
     *
     * @param subProject the subproject with its new values; its id decides which subproject is updated
     */
    public void update(SubProject subProject) {
        jdbcTemplate.update(UPDATE, subProject.getName(), subProject.getStatus().name(), subProject.getStartDate(),
                subProject.getDeadline(), subProject.getId());
    }

    /**
     * Deletes a subproject. Its tasks, subtasks and assignments are deleted with it,
     * because the foreign keys in schema.sql use ON DELETE CASCADE.
     * An id no subproject has deletes nothing and throws no exception, so the service checks that it exists first.
     *
     * @param id the id of the subproject to delete
     */
    public void deleteById(int id) {
        jdbcTemplate.update(DELETE, id);
    }

    /**
     * Finds all subprojects for parent project, earliest deadline first.
     *
     * @param projectId the parent project id
     * @return the subprojects as a list; an empty list if there are none
     */
    public List<SubProject> findSubProjectByProjectId(int projectId)  {
        return jdbcTemplate.query(SELECT_BY_PROJECT_ID, SUB_PROJECT_MAPPER, projectId);
    }

    /**
     * Finds one subproject by its id.
     *
     * @param id the subproject's id
     * @return the subproject, or empty if no subproject has that id
     */
    public Optional<SubProject> findById(int id) {
        return jdbcTemplate.query(SELECT_BY_ID, SUB_PROJECT_MAPPER, id)
                .stream()
                .findFirst();
    }
}
