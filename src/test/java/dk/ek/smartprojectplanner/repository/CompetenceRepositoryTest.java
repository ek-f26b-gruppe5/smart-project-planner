package dk.ek.smartprojectplanner.repository;

import dk.ek.smartprojectplanner.model.Competence;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;
import java.util.Map;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for CompetenceRepository against H2; h2init.sql resets the data before each test.
 * In h2init.sql the list is 1 Projektledelse, 2 UX-design, 3 Frontend, 4 Integration, 5 Test,
 * Mads (employee) has Frontend and Test, and Lea (manager) has none.
 */
@JdbcTest
@ActiveProfiles("test")
@Import(CompetenceRepository.class)
@Sql(scripts = "/h2init.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class CompetenceRepositoryTest {

    private static final int PROJEKTLEDELSE = 1;
    private static final int FRONTEND = 3;
    private static final int INTEGRATION = 4;
    private static final int TEST = 5;

    @Autowired
    private CompetenceRepository competenceRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** The competence ids a user has, read straight from employee_competence so the test doesn't depend on findByUserIds. */
    private List<Integer> competenceIdsOf(int userId) {
        return jdbcTemplate.queryForList(
                "SELECT competence_id FROM employee_competence WHERE user_id = ? ORDER BY competence_id",
                Integer.class, userId);
    }

    /** The names of a list of competences, in order. */
    private List<String> names(List<Competence> competences) {
        return competences.stream().map(Competence::getName).toList();
    }

    // ---------- findAll ----------

    /**
     * The shared list → all five competences, sorted by name.
     */
    @Test
    void findAll_returnsWholeListSortedByName() {
        // Act
        List<Competence> list = competenceRepository.findAll();

        // Assert
        assertEquals(List.of("Frontend", "Integration", "Projektledelse", "Test", "UX-design"), names(list));
    }

    // ---------- findByUserIds ----------

    /**
     * An employee with competences → them, sorted by name.
     */
    @Test
    void findByUserIds_employeeWithCompetences_returnsThemSortedByName() {
        // Act
        Map<Integer, List<Competence>> competences = competenceRepository.findByUserIds(List.of(EMPLOYEE_ID));

        // Assert
        assertEquals(List.of("Frontend", "Test"), names(competences.get(EMPLOYEE_ID)));
    }

    /**
     * A user without competences → not in the map at all.
     */
    @Test
    void findByUserIds_userWithoutCompetences_isMissingFromMap() {
        // Act
        Map<Integer, List<Competence>> competences = competenceRepository.findByUserIds(List.of(MANAGER_ID));

        // Assert
        assertFalse(competences.containsKey(MANAGER_ID));
    }

    /**
     * Several users in one call → each user gets only their own competences.
     */
    @Test
    void findByUserIds_severalUsers_groupsByUser() {
        // Arrange: Lea gets Projektledelse, so both users have something
        competenceRepository.replaceForUser(MANAGER_ID, List.of(PROJEKTLEDELSE));

        // Act
        Map<Integer, List<Competence>> competences = competenceRepository.findByUserIds(List.of(MANAGER_ID, EMPLOYEE_ID));

        // Assert
        assertEquals(List.of("Projektledelse"), names(competences.get(MANAGER_ID)));
        assertEquals(List.of("Frontend", "Test"), names(competences.get(EMPLOYEE_ID)));
    }

    /**
     * No user ids → an empty map, and no "IN ()" query that would fail.
     */
    @Test
    void findByUserIds_noUserIds_returnsEmptyMap() {
        // Act
        Map<Integer, List<Competence>> competences = competenceRepository.findByUserIds(List.of());

        // Assert
        assertTrue(competences.isEmpty());
    }

    // ---------- replaceForUser ----------

    /**
     * A new set → the old competences are gone and only the new one is left.
     */
    @Test
    void replaceForUser_newSet_replacesOldOnes() {
        // Act
        competenceRepository.replaceForUser(EMPLOYEE_ID, List.of(INTEGRATION));

        // Assert
        assertEquals(List.of(INTEGRATION), competenceIdsOf(EMPLOYEE_ID));
    }

    /**
     * Keeping one and adding one → both are saved (Frontend kept, Integration added, Test removed).
     */
    @Test
    void replaceForUser_keepAndAdd_savesExactlyTheNewSet() {
        // Act
        competenceRepository.replaceForUser(EMPLOYEE_ID, List.of(FRONTEND, INTEGRATION));

        // Assert
        assertEquals(List.of(FRONTEND, INTEGRATION), competenceIdsOf(EMPLOYEE_ID));
    }

    /**
     * An empty list → all the user's competences are removed.
     */
    @Test
    void replaceForUser_emptyList_removesAll() {
        // Act
        competenceRepository.replaceForUser(EMPLOYEE_ID, List.of());

        // Assert
        assertEquals(List.of(), competenceIdsOf(EMPLOYEE_ID));
    }

    /**
     * Changing one user → other users' competences are left alone.
     */
    @Test
    void replaceForUser_oneUser_leavesOtherUsersAlone() {
        // Act
        competenceRepository.replaceForUser(MANAGER_ID, List.of(PROJEKTLEDELSE));

        // Assert
        assertEquals(List.of(FRONTEND, TEST), competenceIdsOf(EMPLOYEE_ID));
    }

    /**
     * An id that isn't in the list → the foreign key rejects it (the service checks first, so users never see this).
     */
    @Test
    void replaceForUser_unknownCompetenceId_failsOnForeignKey() {
        // Act + Assert
        assertThrows(DataIntegrityViolationException.class,
                () -> competenceRepository.replaceForUser(EMPLOYEE_ID, List.of(999)));
    }
}