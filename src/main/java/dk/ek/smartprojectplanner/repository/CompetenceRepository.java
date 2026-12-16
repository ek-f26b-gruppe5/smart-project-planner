package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.Competence;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SQL for competences (US14): the shared list in the competence table,
 * and which employees have which competences in the employee_competence table.
 */
@Repository
public class CompetenceRepository {

    private static final String SELECT_ALL =
            "SELECT id, name FROM competence ORDER BY name";
    // %s becomes one ? per user id; the ids are still bound as parameters, never written into the SQL
    private static final String SELECT_BY_USER_IDS =
            "SELECT ec.user_id, c.id, c.name "
                    + "FROM employee_competence ec JOIN competence c ON c.id = ec.competence_id "
                    + "WHERE ec.user_id IN (%s) ORDER BY c.name";
    private static final String DELETE_BY_USER_ID =
            "DELETE FROM employee_competence WHERE user_id = ?";
    private static final String INSERT =
            "INSERT INTO employee_competence (user_id, competence_id) VALUES (?, ?)";

    private static final RowMapper<Competence> COMPETENCE_MAPPER =
            (rs, rowNum) -> new Competence(rs.getInt("id"), rs.getString("name"));

    private final JdbcTemplate jdbcTemplate;

    public CompetenceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Finds the whole shared list, e.g. for the checkboxes on the Medarbejdere page.
     *
     * @return every competence, sorted by name; an empty list if there are none
     */
    public List<Competence> findAll() {
        return jdbcTemplate.query(SELECT_ALL, COMPETENCE_MAPPER);
    }

    /**
     * Finds the competences of several users in one query, e.g. every employee on the Medarbejdere page.
     *
     * @param userIds the users' ids
     * @return each user's competences by user id, sorted by name; a user with none is not in the map
     */
    public Map<Integer, List<Competence>> findByUserIds(List<Integer> userIds) {
        Map<Integer, List<Competence>> competencesByUserId = new HashMap<>();
        if (userIds.isEmpty()) {
            return competencesByUserId;   // "IN ()" is not valid SQL
        }

        String placeholders = String.join(", ", Collections.nCopies(userIds.size(), "?"));
        jdbcTemplate.query(String.format(SELECT_BY_USER_IDS, placeholders), rs -> {
            int userId = rs.getInt("user_id");
            Competence competence = COMPETENCE_MAPPER.mapRow(rs, 0);
            competencesByUserId.computeIfAbsent(userId, id -> new ArrayList<>()).add(competence);
        }, userIds.toArray());
        return competencesByUserId;
    }

    /**
     * Replaces a user's competences: removes them all, then adds the given ones.
     * The two steps must run in one transaction, which the service provides.
     *
     * @param userId        the user's id
     * @param competenceIds the competences to give the user, without duplicates; an empty list removes all
     */
    public void replaceForUser(int userId, List<Integer> competenceIds) {
        jdbcTemplate.update(DELETE_BY_USER_ID, userId);
        if (competenceIds.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(INSERT, competenceIds, competenceIds.size(), (ps, competenceId) -> {
            ps.setInt(1, userId);
            ps.setInt(2, competenceId);
        });
    }
}