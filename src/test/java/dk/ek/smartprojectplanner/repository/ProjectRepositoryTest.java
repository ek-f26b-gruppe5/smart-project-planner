package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.Project;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

/** Integration tests for ProjectRepository against H2; h2init.sql resets the data before each test. */
@SpringBootTest
@ActiveProfiles("test")
@Sql("/h2init.sql")
class ProjectRepositoryTest {

    @Autowired
    private ProjectRepository projectRepository;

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