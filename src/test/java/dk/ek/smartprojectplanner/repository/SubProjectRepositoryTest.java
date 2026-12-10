package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

/** Integration tests for SubProjectRepository against H2; h2init.sql resets the data before each test. */
@JdbcTest
@ActiveProfiles("test")
@Import(SubProjectRepository.class)
@Sql(scripts = "/h2init.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class SubProjectRepositoryTest {

    @Autowired
    private SubProjectRepository subProjectRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ---------- findSubProjectByProjectId ----------

    /**
     * The webshop project → its two subprojects from h2init.sql, in order, with all fields.
     */
    @Test
    void findSubProjectByProjectId_existingProject_returnsOrderedSubProjects() {
        // Arrange: h2init.sql gives the project two subprojects

        // Act
        List<SubProject> result = subProjectRepository.findSubProjectByProjectId(PROJECT_ID);

        // Assert
        assertEquals(2, result.size());

        SubProject first = result.getFirst();
        assertEquals(1, first.getId());
        assertEquals(PROJECT_ID, first.getProjectId());
        assertEquals(DESIGN_SUBPROJECT_NAME, first.getName());
        assertEquals(SubProjectStatus.NOT_STARTED, first.getStatus());
        assertEquals(LocalDate.of(2027, 3, 1), first.getStartDate());
        assertEquals(LocalDate.of(2027, 3, 20), first.getDeadline());

        SubProject second = result.get(1);
        assertEquals(2, second.getId());
        assertEquals(CHECKOUT_SUBPROJECT_NAME, second.getName());
        assertEquals(SubProjectStatus.IN_PROGRESS, second.getStatus());
    }

    /**
     * A project id that doesn't exist → an empty list.
     */
    @Test
    void findSubProjectByProjectId_unknownProject_returnsEmptyList() {
        // Arrange: no project has id 9999

        // Act
        List<SubProject> result = subProjectRepository.findSubProjectByProjectId(9999);

        // Assert
        assertTrue(result.isEmpty());
    }

    // ---------- findById ----------

    /**
     * An existing id → that subproject with its period.
     */
    @Test
    void findById_existingSubProject_returnsIt() {
        // Act
        Optional<SubProject> result = subProjectRepository.findById(1);

        // Assert
        assertTrue(result.isPresent());
        assertEquals(DESIGN_SUBPROJECT_NAME, result.get().getName());
        assertEquals(LocalDate.of(2027, 3, 1), result.get().getStartDate());
        assertEquals(LocalDate.of(2027, 3, 20), result.get().getDeadline());
    }

    /**
     * An id no subproject has → empty.
     */
    @Test
    void findById_unknownId_returnsEmpty() {
        // Act + Assert
        assertTrue(subProjectRepository.findById(9999).isEmpty());
    }

    // ---------- save ----------

    /**
     * Saves a subproject → gets a new id (from 100) back, the id is set on the object, and the row is in the database with the status as its code.
     */
    @Test
    void save_newSubProject_generatesIdAndStoresRow() {
        // Arrange: a new phase after the two in h2init.sql
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NEW_SUBPROJECT_NAME);
        subProject.setStatus(SubProjectStatus.DONE);
        subProject.setStartDate(LocalDate.of(2027, 4, 26));
        subProject.setDeadline(LocalDate.of(2027, 5, 15));

        // Act
        int generatedId = subProjectRepository.save(subProject);

        // Assert: h2init.sql restarts the ids at 100, so a new row gets 100 or more
        assertTrue(generatedId >= 100);
        assertEquals(generatedId, subProject.getId());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sub_project WHERE id = ? AND status = ?",
                Integer.class,
                generatedId,
                "DONE"
        );
        assertEquals(1, count);
    }

    // ---------- update ----------

    /**
     * Updates one subproject → its four fields change, its project and the other subproject do not.
     */
    @Test
    void update_existingSubProject_changesOnlyThatSubProject() {
        // Arrange
        SubProject subProject = subProjectRepository.findById(DESIGN_SUBPROJECT_ID).orElseThrow();
        subProject.setName("Nyt navn");
        subProject.setStatus(SubProjectStatus.DONE);
        subProject.setStartDate(LocalDate.of(2027, 3, 2));
        subProject.setDeadline(LocalDate.of(2027, 3, 19));

        // Act
        subProjectRepository.update(subProject);

        // Assert
        SubProject updated = subProjectRepository.findById(DESIGN_SUBPROJECT_ID).orElseThrow();
        assertEquals("Nyt navn", updated.getName());
        assertEquals(SubProjectStatus.DONE, updated.getStatus());
        assertEquals(LocalDate.of(2027, 3, 2), updated.getStartDate());
        assertEquals(LocalDate.of(2027, 3, 19), updated.getDeadline());
        assertEquals(PROJECT_ID, updated.getProjectId());

        SubProject other = subProjectRepository.findById(2).orElseThrow();
        assertEquals(CHECKOUT_SUBPROJECT_NAME, other.getName());
    }

    // ---------- deleteById ----------

    /** Counts rows straight in the database, so the delete tests don't depend on the other repositories. */
    private int count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }

    /**
     * Deletes the design subproject → its tasks, subtasks and assignments are gone too (US8),
     * while the project and the other subproject stay.
     */
    @Test
    void deleteById_existingSubProject_deletesEverythingBelowItOnly() {
        // Arrange: h2init.sql has tasks 1 and 2 in the design subproject and Mads on task 1; add a subtask under task 1
        jdbcTemplate.update("INSERT INTO task (sub_project_id, parent_task_id, name, hours, deadline) VALUES (?, ?, ?, ?, ?)",
                DESIGN_SUBPROJECT_ID, 1, "Delopgave til skitser", 4, START.plusDays(4));
        // the rows are there before; otherwise the test could pass without anything being deleted
        assertEquals(3, count("SELECT COUNT(*) FROM task WHERE sub_project_id = ?", DESIGN_SUBPROJECT_ID));
        assertEquals(1, count("SELECT COUNT(*) FROM task_user WHERE task_id = ?", 1));

        // Act
        subProjectRepository.deleteById(DESIGN_SUBPROJECT_ID);

        // Assert
        assertTrue(subProjectRepository.findById(DESIGN_SUBPROJECT_ID).isEmpty());
        assertEquals(0, count("SELECT COUNT(*) FROM task WHERE sub_project_id = ?", DESIGN_SUBPROJECT_ID));
        assertEquals(0, count("SELECT COUNT(*) FROM task_user WHERE task_id = ?", 1));
        assertEquals(1, count("SELECT COUNT(*) FROM project WHERE id = ?", PROJECT_ID));
        assertTrue(subProjectRepository.findById(2).isPresent());
    }

    /**
     * An id no subproject has → nothing is deleted and no exception; that is why the service checks first.
     */
    @Test
    void deleteById_unknownId_deletesNothing() {
        // Act + Assert
        assertDoesNotThrow(() -> subProjectRepository.deleteById(9999));
        assertEquals(2, subProjectRepository.findSubProjectByProjectId(PROJECT_ID).size());
    }

    // ---------- status constraint ----------

    /**
     * A subproject without a status → rejected by the database (status is NOT NULL).
     */
    @Test
    void save_withoutStatus_isRejectedByDatabase() {
        // Arrange: the service always sets a status; this is the database as the last line of defence
        SubProject subProject = new SubProject(null, PROJECT_ID, NEW_SUBPROJECT_NAME, null, START, DEADLINE);

        // Act + Assert
        assertThrows(DataIntegrityViolationException.class, () -> subProjectRepository.save(subProject));
    }

    /**
     * A status that isn't one of the three codes (e.g. the Danish text) → rejected by the CHECK constraint.
     */
    @Test
    void insert_unknownStatusCode_isRejectedByCheckConstraint() {
        // Arrange: written straight to the table, since the enum can't hold an unknown code
        String insert = "INSERT INTO sub_project (project_id, name, status, start_date, deadline) "
                + "VALUES (?, ?, ?, ?, ?)";

        // Act + Assert
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(insert, PROJECT_ID, NEW_SUBPROJECT_NAME, "Ikke startet", START, DEADLINE));
    }
}