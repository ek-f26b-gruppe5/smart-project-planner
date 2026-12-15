package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.Role;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Repository
public class UserRepository {

    private static final String INSERT_USER =
            "INSERT INTO app_user (name, email, password_hash, role, weekly_hours) VALUES (?, ?, ?, ?, ?)";
    private static final String SELECT_BY_EMAIL =
            "SELECT id, name, email, role, weekly_hours FROM app_user WHERE email = ?";
    private static final String SELECT_PASSWORD_HASH =
            "SELECT password_hash FROM app_user WHERE id = ?";
    // ORDER BY role: 'EMPLOYEE' comes before 'MANAGER', so the employees are listed first
    private static final String SELECT_ALL =
            "SELECT id, name, email, role, weekly_hours FROM app_user ORDER BY role, name";
    private static final String SELECT_BY_ID =
            "SELECT id, name, email, role, weekly_hours FROM app_user WHERE id = ?";
    private static final String UPDATE_DETAILS =
            "UPDATE app_user SET name = ?, email = ?, weekly_hours = ? WHERE id = ?";
    private static final String DELETE_BY_ID =
            "DELETE FROM app_user WHERE id = ?";
    private static final String SELECT_ALL_EMPLOYEES =
            "SELECT id, name, email, role, weekly_hours FROM app_user WHERE role = 'EMPLOYEE' ORDER BY name";

    // Turns one row into one User, without the password hash; the column names must match schema.sql.
    // Package-private, so TaskAssignmentRepository builds users the same way.
    // Every query that uses it must select weekly_hours too (US16)
    static final RowMapper<User> USER_MAPPER = (rs, rowNum) -> {
        User user = new User(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("email"),
                Role.valueOf(rs.getString("role")));
        user.setWeeklyHours(rs.getInt("weekly_hours"));
        return user;
    };

    private final JdbcTemplate jdbcTemplate;

    public UserRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Finds the user with the given e-mail.
     *
     * @param email the e-mail to look for; must match exactly
     * @return the user, or empty if no user has that e-mail
     */
    public Optional<User> findByEmail(String email) {
        return jdbcTemplate.query(SELECT_BY_EMAIL, USER_MAPPER, email)
                .stream()
                .findFirst();
    }

    /**
     * Finds a user's password hash, for checking a password at login. Kept out of User, so a hash can never reach a page.
     *
     * @param userId the user's id
     * @return the BCrypt hash, or empty if no user has that id
     */
    public Optional<String> findPasswordHash(int userId) {
        return jdbcTemplate.queryForList(SELECT_PASSWORD_HASH, String.class, userId)
                .stream()
                .findFirst();
    }

    /**
     * Saves a new user. The password must already be hashed.
     *
     * @param name         the user's name
     * @param email        the user's e-mail, already trimmed and lower-cased
     * @param passwordHash the BCrypt hash of the password
     * @param role         the user's role; the service decides it, the repository just stores it
     * @param weeklyHours  the hours per week the user can work (US16), 0–60
     * @return the id the database gave the new user
     * @throws org.springframework.dao.DataIntegrityViolationException if the e-mail is taken or the hours are out of range
     */
    public int save(String name, String email, String passwordHash, Role role, int weeklyHours) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(INSERT_USER, new String[]{"id"});
            ps.setString(1, name);
            ps.setString(2, email);
            ps.setString(3, passwordHash);
            ps.setString(4, role.name());
            ps.setInt(5, weeklyHours);
            return ps;
        }, keyHolder);
        return Objects.requireNonNull(keyHolder.getKey(), "No id returned").intValue();
    }

    /**
     * Changes a user's name, e-mail and weekly hours (US18, US16). The role and password are left as they are.
     *
     * @param id          the user to change
     * @param name        the new name, already trimmed
     * @param email       the new e-mail, already trimmed and lower-cased
     * @param weeklyHours the hours per week the user can work, 0–60
     * @throws org.springframework.dao.DataIntegrityViolationException if another user has the e-mail (UNIQUE),
     *                                                                  or the hours are out of range (CHECK)
     */
    public void updateDetails(int id, String name, String email, int weeklyHours) {
        jdbcTemplate.update(UPDATE_DETAILS, name, email, weeklyHours, id);
    }

    /**
     * Deletes a user. The database removes the user's task assignments and competences
     * by itself (ON DELETE CASCADE on task_user and employee_competence); the tasks stay.
     *
     * @param id the user to delete
     * @throws org.springframework.dao.DataIntegrityViolationException if the user is still a project's manager
     */
    public void deleteById(int id) {
        jdbcTemplate.update(DELETE_BY_ID, id);
    }

    /**
     * Finds every user for the Medarbejdere page: employees first, then managers, each sorted by name.
     *
     * @return the users without their password hashes; an empty list if there are none
     */
    public List<User> findAll() {
        return jdbcTemplate.query(SELECT_ALL, USER_MAPPER);
    }

    /**
     * Finds one user for the edit panel or the delete dialog.
     *
     * @param id the user's id
     * @return the user without the password hash, or empty if no user has that id
     */
    public Optional<User> findById(int id) {
        return jdbcTemplate.query(SELECT_BY_ID, USER_MAPPER, id)
                .stream()
                .findFirst();
    }

    /**
     * Finds every employee, e.g. for the list a manager picks a task's assignees from.
     *
     * @return the employees without their password hashes, sorted by name; an empty list if there are none
     */
    public List<User> findAllEmployees() {
        return jdbcTemplate.query(SELECT_ALL_EMPLOYEES, USER_MAPPER);
    }
}