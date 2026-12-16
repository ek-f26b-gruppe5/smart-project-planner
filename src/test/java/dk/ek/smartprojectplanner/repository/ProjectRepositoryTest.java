package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.Project;
import org.junit.jupiter.api.Test;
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
import static org.junit.jupiter.api.Assertions.*;

/** Integration tests for ProjectRepository against H2; h2init.sql resets the data before each test. */
@JdbcTest
@ActiveProfiles("test")
@Import(ProjectRepository.class)
@Sql(scripts = "/h2init.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProjectRepositoryTest {

    // The rows below project 1 in h2init.sql: subproject 1 and 2, task 1 and 2 (in subproject 1), Mads on task 1
    private static final int CHECKOUT_SUBPROJECT_ID = 2;
    private static final int SKETCH_TASK_ID = 1;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** Counts rows straight in the database, so the delete tests don't depend on the other repositories. */
    private int count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }

    // ---------- findByAssignee: an employee's "Mine projekter" (US16) ----------

    /** Mads is on task 1 in project 1 → project 1; Lea isn't on any task → nothing. */
    @Test
    void findByAssignee_employeeOnATask_getsThatProject() {
        // Act
        List<Project> madsProjects = projectRepository.findByAssignee(EMPLOYEE_ID);
        List<Project> leaProjects = projectRepository.findByAssignee(MANAGER_ID);

        // Assert
        assertEquals(List.of(PROJECT_ID), madsProjects.stream().map(Project::getId).toList());
        assertTrue(leaProjects.isEmpty());
    }

    /** Mads on both tasks of project 1 → the project comes once, not once per task. */
    @Test
    void findByAssignee_severalTasksInOneProject_listsItOnce() {
        // Arrange: Mads is already on task 1; put him on task 2 too
        jdbcTemplate.update("INSERT INTO task_user (task_id, user_id) VALUES (2, ?)", EMPLOYEE_ID);

        // Act
        List<Project> projects = projectRepository.findByAssignee(EMPLOYEE_ID);

        // Assert
        assertEquals(1, projects.size());
    }

    // ---------- findByManagerId ----------

    /**
     * The manager's list contains their project and not the employee's project.
     */
    @Test
    void findByManagerId_onlyReturnsThatManagersProjects() {
        // Arrange
        projectRepository.save(new Project(null, MANAGER_ID, "Mit projekt", null, START, DEADLINE));
        projectRepository.save(new Project(null, EMPLOYEE_ID, "Andens projekt", null, START, DEADLINE));

        // Act
        List<String> names = projectRepository.findByManagerId(MANAGER_ID).stream()
                .map(Project::getName)
                .toList();

        // Assert
        assertTrue(names.contains("Mit projekt"));
        assertFalse(names.contains("Andens projekt"));
    }

    // ---------- findById ----------

    /**
     * The project from h2init.sql → found with all its fields.
     */
    @Test
    void findById_existingProject_returnsIt() {
        // Act
        Optional<Project> project = projectRepository.findById(PROJECT_ID);

        // Assert
        assertTrue(project.isPresent());
        assertEquals(MANAGER_ID, project.get().getManagerId());
        assertEquals(PROJECT_NAME, project.get().getName());
        assertEquals(START, project.get().getStartDate());
        assertEquals(DEADLINE, project.get().getDeadline());
    }

    /**
     * An id no project has → empty.
     */
    @Test
    void findById_unknownId_returnsEmpty() {
        // Act
        Optional<Project> project = projectRepository.findById(9999);

        // Assert
        assertTrue(project.isEmpty());
    }

    // ---------- save ----------

    /**
     * Saves a project, gets an id back, then finds the project by that id and compares all four fields.
     */
    @Test
    void save_validProject_canBeFoundByReturnedIdWithAllFields() {
        // Arrange
        Project project = new Project(null, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);

        // Act
        int id = projectRepository.save(project);

        // Assert
        Project saved = projectRepository.findByManagerId(MANAGER_ID).stream()
                .filter(p -> p.getId() == id)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Saved project not found by its id " + id));
        assertEquals(PROJECT_NAME, saved.getName());
        assertEquals(PROJECT_DESCRIPTION, saved.getDescription());
        assertEquals(START, saved.getStartDate());
        assertEquals(DEADLINE, saved.getDeadline());
    }

    /**
     * Saves a project with description = null and checks it comes back as null.
     */
    @Test
    void save_withoutDescription_storesNull() {
        // Arrange
        Project project = new Project(null, MANAGER_ID, "Uden beskrivelse", null, START, DEADLINE);

        // Act
        int id = projectRepository.save(project);

        // Assert
        Project saved = projectRepository.findByManagerId(MANAGER_ID).stream()
                .filter(p -> p.getId() == id)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Saved project not found by its id " + id));
        assertNull(saved.getDescription());
    }

    // ---------- update ----------

    /**
     * Updates one project → its four fields change, its manager and the other project do not.
     */
    @Test
    void update_existingProject_changesOnlyThatProject() {
        // Arrange
        int otherId = projectRepository.save(new Project(null, MANAGER_ID, "Andet projekt", null, START, DEADLINE));
        Project project = projectRepository.findById(PROJECT_ID).orElseThrow();
        project.setName("Nyt navn");
        project.setDescription("Ny beskrivelse");
        project.setStartDate(START.plusDays(1));
        project.setDeadline(DEADLINE.plusDays(1));

        // Act
        projectRepository.update(project);

        // Assert
        Project updated = projectRepository.findById(PROJECT_ID).orElseThrow();
        assertEquals("Nyt navn", updated.getName());
        assertEquals("Ny beskrivelse", updated.getDescription());
        assertEquals(START.plusDays(1), updated.getStartDate());
        assertEquals(DEADLINE.plusDays(1), updated.getDeadline());
        assertEquals(MANAGER_ID, updated.getManagerId());

        Project other = projectRepository.findById(otherId).orElseThrow();
        assertEquals("Andet projekt", other.getName());
    }

    // ---------- deleteById ----------

    /**
     * Deletes the project from h2init.sql → its subprojects, tasks, subtasks and assignments are gone too (US8).
     */
    @Test
    void deleteById_existingProject_deletesEverythingBelowIt() {
        // Arrange: h2init.sql has no subtasks, so add one under task 1
        jdbcTemplate.update("INSERT INTO task (sub_project_id, parent_task_id, name, hours, deadline) VALUES (?, ?, ?, ?, ?)",
                DESIGN_SUBPROJECT_ID, SKETCH_TASK_ID, "Delopgave til skitser", 4, START.plusDays(4));
        // the rows are there before; otherwise the test could pass without anything being deleted
        assertEquals(2, count("SELECT COUNT(*) FROM sub_project WHERE project_id = ?", PROJECT_ID));
        assertEquals(3, count("SELECT COUNT(*) FROM task WHERE sub_project_id IN (?, ?)",
                DESIGN_SUBPROJECT_ID, CHECKOUT_SUBPROJECT_ID));
        assertEquals(1, count("SELECT COUNT(*) FROM task_user WHERE task_id = ?", SKETCH_TASK_ID));

        // Act
        projectRepository.deleteById(PROJECT_ID);

        // Assert
        assertTrue(projectRepository.findById(PROJECT_ID).isEmpty());
        assertEquals(0, count("SELECT COUNT(*) FROM sub_project WHERE project_id = ?", PROJECT_ID));
        assertEquals(0, count("SELECT COUNT(*) FROM task WHERE sub_project_id IN (?, ?)",
                DESIGN_SUBPROJECT_ID, CHECKOUT_SUBPROJECT_ID));
        assertEquals(0, count("SELECT COUNT(*) FROM task_user WHERE task_id = ?", SKETCH_TASK_ID));
    }

    /**
     * Deletes one project → the other project is still there.
     */
    @Test
    void deleteById_existingProject_leavesOtherProjects() {
        // Arrange
        int otherId = projectRepository.save(new Project(null, MANAGER_ID, "Andet projekt", null, START, DEADLINE));

        // Act
        projectRepository.deleteById(PROJECT_ID);

        // Assert
        assertTrue(projectRepository.findById(otherId).isPresent());
    }

    /**
     * An id no project has → nothing is deleted and no exception; that is why the service checks first.
     */
    @Test
    void deleteById_unknownId_deletesNothing() {
        // Act + Assert
        assertDoesNotThrow(() -> projectRepository.deleteById(9999));
        assertTrue(projectRepository.findById(PROJECT_ID).isPresent());
    }

    // ---------- database rules ----------

    /**
     * manager_id = 999 → exception from the foreign key.
     */
    @Test
    void save_unknownManager_isRejectedByForeignKey() {
        // Arrange
        Project project = new Project(null, 999, "Forkert ejer", null, START, DEADLINE);

        // Act + Assert
        assertThrows(DataIntegrityViolationException.class, () -> projectRepository.save(project));
    }

    /**
     * A deadline before the start date → exception from the database.
     */
    @Test
    void save_deadlineBeforeStart_isRejectedByCheckConstraint() {
        // Arrange: the service stops this first; the database is the last line of defence
        Project project = new Project(null, MANAGER_ID, "Baglæns", null, DEADLINE, START);

        // Act + Assert
        assertThrows(DataIntegrityViolationException.class, () -> projectRepository.save(project));
    }
}