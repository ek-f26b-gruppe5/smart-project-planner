package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.SubProject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.time.LocalDate;
import java.util.List;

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


    /**
     * query H2db for entries by projectid 1.<BR>
     * Then count matching dummy data
     */
    @Test
    void findSubProjectByProjectId_returnsSeededSubProjects() {
        List<SubProject> result = subProjectRepository.findSubProjectByProjectId(1);

        assertEquals(2, result.size());
    }

    /**
     * Save SubProject in H2db, then check id. Id start from 100.
     */
    @Test
    void save_insertsSubProjectAndGeneratesId() {
        SubProject subProject = new SubProject();
        subProject.setProjectId(1);
        subProject.setName("Test og Debug");
        subProject.setHours(40);
        subProject.setStartDate(LocalDate.of(2027, 4, 26));
        subProject.setDeadline(LocalDate.of(2027, 5, 15));

        int generatedId = subProjectRepository.save(subProject);

        // Patrick put this constrain on project tables, so i put it on subprojects as well:
        // ALTER TABLE sub_project ALTER COLUMN id RESTART WITH 100 ie: new subprojects starts from id 100
        //only in H2db
        assertTrue(generatedId >= 100);
        assertEquals(generatedId, subProject.getId());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sub_project WHERE id = ? AND hours = ?",
                Integer.class,
                generatedId,
                40
        );
        assertNotNull(count);
        assertEquals(1, count);
    }

    /**
     * Look non-existing project and expect to get empty list
     */
    @Test
    void findById_nonExistentId_returnsEmptyList() {
        List<SubProject> result = subProjectRepository.findSubProjectByProjectId(9999);

        assertTrue(result.isEmpty());
    }

    /**
     * Get all dummy data for subprojects on parent-project id'ed 1 and test for id, name, date and hours
     */
    @Test
    void findSubProjectByProjectId_existingProject_returnsOrderedSubProjects() {
        // Act
        List<SubProject> result = subProjectRepository.findSubProjectByProjectId(1);

        // Assert
        assertEquals(2, result.size());

        SubProject first = result.getFirst();
        assertEquals(1, first.getId());
        assertEquals(1, first.getProjectId());
        assertEquals("UnderProjekt#1", first.getName());
        assertEquals(24, first.getHours());
        assertEquals(LocalDate.of(2027, 3, 1), first.getStartDate());
        assertEquals(LocalDate.of(2027, 3, 20), first.getDeadline());

        SubProject second = result.get(1);
        assertEquals(2, second.getId());
        assertEquals("UnderProjekt#2", second.getName());
        assertEquals(60, second.getHours());
    }

}