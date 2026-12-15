package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Integration tests for UserRepository against H2; h2init.sql resets the data before each test. */
@JdbcTest
@ActiveProfiles("test")
@Import(UserRepository.class)
@Sql(scripts = "/h2init.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;   // to check task_user and task directly after a delete

    // ---------- findByEmail ----------

    @Test
    void findByEmail_existingEmail_returnsUserWithRole() {
        // Act
        Optional<User> user = userRepository.findByEmail(MANAGER_EMAIL);

        // Assert
        assertTrue(user.isPresent());
        assertEquals(MANAGER_NAME, user.get().getName());
        assertEquals(Role.MANAGER, user.get().getRole());
    }

    @Test
    void findByEmail_unknownEmail_returnsEmpty() {
        // Act
        Optional<User> user = userRepository.findByEmail(UNKNOWN_EMAIL);

        // Assert
        assertTrue(user.isEmpty());
    }

    // ---------- findPasswordHash ----------

    /** Finds the stored password hash of an existing user. */
    @Test
    void findPasswordHash_existingUser_returnsHash() {
        // Act
        Optional<String> hash = userRepository.findPasswordHash(MANAGER_ID);

        // Assert
        assertTrue(hash.isPresent());
        assertEquals(SEEDED_PASSWORD_HASH, hash.get());
    }

    /** Returns empty for an id no user has. */
    @Test
    void findPasswordHash_unknownId_returnsEmpty() {
        // Act
        Optional<String> hash = userRepository.findPasswordHash(UNKNOWN_USER_ID);

        // Assert
        assertTrue(hash.isEmpty());
    }

    // ---------- save ----------

    /** Saves a user → gets a new id (from 100) back, and the user can be found by that id. */
    @Test
    void save_newUser_returnsGeneratedId() {
        // Act
        int generatedId = userRepository.save(NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, "hash", Role.EMPLOYEE, User.DEFAULT_WEEKLY_HOURS);

        // Assert: h2init.sql restarts the ids at 100, so a new row gets 100 or more
        assertTrue(generatedId >= 100);
        Optional<User> saved = userRepository.findById(generatedId);
        assertTrue(saved.isPresent());
        assertEquals(NEW_EMPLOYEE_EMAIL, saved.get().getEmail());
    }

    /**
     * Saves a user with role MANAGER and finds them again with that role.
     */
    @Test
    void save_withRole_storesThatRole() {
        // Arrange: MANAGER on purpose, because the database default is EMPLOYEE.
        // If save ignored the role, the user would come back as EMPLOYEE and the test would fail

        // Act
        userRepository.save(NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, "hash", Role.MANAGER, User.DEFAULT_WEEKLY_HOURS);

        // Assert
        Optional<User> saved = userRepository.findByEmail(NEW_EMPLOYEE_EMAIL);
        assertTrue(saved.isPresent());
        assertEquals(NEW_EMPLOYEE_NAME, saved.get().getName());
        assertEquals(Role.MANAGER, saved.get().getRole());
    }

    // ---------- findAllEmployees ----------

    /**
     * Only employees come back, sorted by name; the manager is left out.
     */
    @Test
    void findAllEmployees_returnsOnlyEmployeesSortedByName() {
        // Arrange: a second employee whose name sorts before "Mads Medarbejder"
        userRepository.save("Anna Ansat", "anna.ansat@example.com", "hash", Role.EMPLOYEE, User.DEFAULT_WEEKLY_HOURS);

        // Act
        List<User> employees = userRepository.findAllEmployees();

        // Assert
        assertEquals(List.of("Anna Ansat", EMPLOYEE_NAME), employees.stream().map(User::getName).toList());
        assertTrue(employees.stream().allMatch(e -> e.getRole() == Role.EMPLOYEE));
    }

    // ---------- findAll / findById ----------

    /**
     * Both users from h2init.sql come back, the employee before the manager.
     */
    @Test
    void findAll_returnsEveryUserWithEmployeesFirst() {
        // Act
        List<User> users = userRepository.findAll();

        // Assert
        assertEquals(2, users.size());
        assertEquals(EMPLOYEE_NAME, users.get(0).getName());
        assertEquals(Role.EMPLOYEE, users.get(0).getRole());
        assertEquals(MANAGER_NAME, users.get(1).getName());
        assertEquals(Role.MANAGER, users.get(1).getRole());
    }

    /**
     * An existing id → that user's name, e-mail and role.
     */
    @Test
    void findById_existingId_returnsUser() {
        // Act
        Optional<User> user = userRepository.findById(EMPLOYEE_ID);

        // Assert
        assertTrue(user.isPresent());
        assertEquals(EMPLOYEE_NAME, user.get().getName());
        assertEquals(EMPLOYEE_EMAIL, user.get().getEmail());
        assertEquals(Role.EMPLOYEE, user.get().getRole());
    }

    /**
     * An id no user has → empty.
     */
    @Test
    void findById_unknownId_returnsEmpty() {
        // Act
        Optional<User> user = userRepository.findById(UNKNOWN_USER_ID);

        // Assert
        assertTrue(user.isEmpty());
    }

    // ---------- updateDetails (US18) ----------

    /**
     * Changes the name and e-mail; the role stays the same.
     */
    @Test
    void updateDetails_changesNameAndEmailButNotRole() {
        // Act
        userRepository.updateDetails(EMPLOYEE_ID, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, User.DEFAULT_WEEKLY_HOURS);

        // Assert
        User user = userRepository.findById(EMPLOYEE_ID).orElseThrow();
        assertEquals(NEW_EMPLOYEE_NAME, user.getName());
        assertEquals(NEW_EMPLOYEE_EMAIL, user.getEmail());
        assertEquals(Role.EMPLOYEE, user.getRole());
    }

    /**
     * Another user's e-mail → the database's UNIQUE rule rejects it.
     */
    @Test
    void updateDetails_emailOfAnotherUser_throwsDataIntegrityViolation() {
        // Act + Assert
        assertThrows(DataIntegrityViolationException.class,
                () -> userRepository.updateDetails(EMPLOYEE_ID, EMPLOYEE_NAME, MANAGER_EMAIL, User.DEFAULT_WEEKLY_HOURS));
    }

    // ---------- deleteById (US19) ----------

    /**
     * Deleting Mads, who is assigned to task 1 in h2init.sql → Mads and the assignment are gone,
     * but the task itself is still there (AC4, ON DELETE CASCADE on task_user).
     */
    @Test
    void deleteById_assignedEmployee_removesUserAndAssignmentButKeepsTask() {
        // Act
        userRepository.deleteById(EMPLOYEE_ID);

        // Assert
        assertTrue(userRepository.findById(EMPLOYEE_ID).isEmpty());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM task_user WHERE user_id = ?", Integer.class, EMPLOYEE_ID));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM task WHERE id = 1", Integer.class));
    }

    /**
     * A manager who is a project's manager → the database refuses (no cascade on project.manager_id).
     * This is why the service never tries to delete managers.
     */
    @Test
    void deleteById_projectManager_throwsDataIntegrityViolation() {
        // Act + Assert
        assertThrows(DataIntegrityViolationException.class, () -> userRepository.deleteById(MANAGER_ID));
    }

    /**
     * Potential ideas for additional tests:
     * constraints: saving an e-mail that already exists throws DataIntegrityViolationException (UNIQUE)
     * roles: the employee from h2init.sql comes back with Role.EMPLOYEE
     * edge cases: an empty string as e-mail returns empty
     * exact match: the repository doesn't lower-case, so an upper-cased e-mail is not found (that's the service's job)
     */

    // ---------- weekly_hours: capacity (US16) ----------

    /** Sets Mads's weekly hours straight in the database, so the read tests don't depend on updateDetails. */
    private void setMadsWeeklyHours(int hours) {
        jdbcTemplate.update("UPDATE app_user SET weekly_hours = ? WHERE id = ?", hours, EMPLOYEE_ID);
    }

    /** A user inserted without weekly_hours, as before US16 → the database gives 37. */
    @Test
    void weeklyHours_notGiven_defaultsTo37() {
        // Arrange
        jdbcTemplate.update("INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, 'hash', 'EMPLOYEE')",
                NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL);

        // Act
        Integer hours = jdbcTemplate.queryForObject(
                "SELECT weekly_hours FROM app_user WHERE email = ?", Integer.class, NEW_EMPLOYEE_EMAIL);

        // Assert
        assertEquals(User.DEFAULT_WEEKLY_HOURS, hours);
    }

    /** Saves a part-time employee with 30 hours → stored as 30. */
    @Test
    void save_withWeeklyHours_storesThem() {
        // Act
        userRepository.save(NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, "hash", Role.EMPLOYEE, 30);

        // Assert
        Integer hours = jdbcTemplate.queryForObject(
                "SELECT weekly_hours FROM app_user WHERE email = ?", Integer.class, NEW_EMPLOYEE_EMAIL);
        assertEquals(30, hours);
    }

    /** Updates Mads to 0 hours (unavailable) → stored, together with his name and e-mail. */
    @Test
    void updateDetails_changesWeeklyHours() {
        // Act
        userRepository.updateDetails(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, 0);

        // Assert
        assertEquals(0, userRepository.findById(EMPLOYEE_ID).orElseThrow().getWeeklyHours());
    }

    /** Mads has 30 hours → every user query reads them: the list, one user and the assignable employees. */
    @Test
    void userQueries_readWeeklyHours() {
        // Arrange
        setMadsWeeklyHours(30);

        // Act
        User fromAll = userRepository.findAll().stream()
                .filter(e -> e.getId() == EMPLOYEE_ID).findFirst().orElseThrow();
        User byId = userRepository.findById(EMPLOYEE_ID).orElseThrow();
        User fromEmployees = userRepository.findAllEmployees().getFirst();

        // Assert
        assertEquals(30, fromAll.getWeeklyHours());
        assertEquals(30, byId.getWeeklyHours());
        assertEquals(30, fromEmployees.getWeeklyHours());
    }

    /** Hours outside 0–60 → the CHECK rule rejects them, even if the service were bypassed. */
    @ParameterizedTest
    @ValueSource(ints = {-1, 61})
    void updateDetails_weeklyHoursOutOfRange_isRejectedByCheck(int hours) {
        // Act + Assert
        assertThrows(DataIntegrityViolationException.class,
                () -> userRepository.updateDetails(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, hours));
    }
}