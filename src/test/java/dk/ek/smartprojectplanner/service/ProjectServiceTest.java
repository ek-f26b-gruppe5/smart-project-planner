package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.repository.ProjectRepository;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit tests for ProjectService: the repositories are mocked. */
@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private SubProjectRepository subProjectRepository;

    @Mock
    private UserService userService;   // owns the "only managers" rule; does nothing unless told to throw

    @InjectMocks
    private ProjectService service;

    /** Builds a project the way the form would send it. */
    private static Project form(String name, String description, LocalDate start, LocalDate deadline) {
        Project p = new Project();
        p.setName(name);
        p.setDescription(description);
        p.setStartDate(start);
        p.setDeadline(deadline);
        return p;
    }

    // ---------- who may create ----------

    /**
     * An employee tries to create a project → ForbiddenException, and the repository is never touched.
     */
    @Test
    void create_creatorIsEmployee_throwsForbiddenAndSavesNothing() {
        // Arrange: valid input, so only the role can be the reason
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);
        Project form = form(PROJECT_NAME, null, START, DEADLINE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> service.create(Role.EMPLOYEE, EMPLOYEE_ID, form));
        verifyNoInteractions(projectRepository);
    }

    /**
     * No role (e.g. a session without one) → ForbiddenException, and nothing is saved.
     */
    @Test
    void create_creatorRoleNull_throwsForbidden() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(null);
        Project form = form(PROJECT_NAME, null, START, DEADLINE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> service.create(null, MANAGER_ID, form));
        verifyNoInteractions(projectRepository);
    }

    /**
     * An employee with invalid input gets ForbiddenException, not a validation message.
     */
    @Test
    void create_creatorIsEmployeeAndInputInvalid_throwsForbiddenNotInvalidInput() {
        // Arrange: both the role and the name are wrong
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);
        Project form = form("", null, null, null);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> service.create(Role.EMPLOYEE, EMPLOYEE_ID, form));
    }

    /**
     * A manager → the service asks UserService to check the role before saving.
     */
    @Test
    void create_manager_checksRoleThenSaves() {
        // Arrange
        Project form = form(PROJECT_NAME, null, START, DEADLINE);

        // Act
        service.create(Role.MANAGER, MANAGER_ID, form);

        // Assert
        verify(userService).requireManager(Role.MANAGER);
        verify(projectRepository).save(any());
    }

    // ---------- valid input ----------

    /**
     * Valid input with spaces around the text → trimmed, saved with the manager's id, and the new id returned.
     */
    @Test
    void create_validInput_trimsAndSavesForManager() {
        // Arrange
        when(projectRepository.save(any())).thenReturn(7);

        // Act
        int id = service.create(Role.MANAGER, MANAGER_ID, form("  " + PROJECT_NAME + "  ", "  " + PROJECT_DESCRIPTION + " ", START, DEADLINE));

        // Assert
        assertEquals(7, id);
        ArgumentCaptor<Project> saved = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).save(saved.capture());
        assertEquals(MANAGER_ID, saved.getValue().getManagerId());
        assertEquals(PROJECT_NAME, saved.getValue().getName());
        assertEquals(PROJECT_DESCRIPTION, saved.getValue().getDescription());
        assertEquals(START, saved.getValue().getStartDate());
        assertEquals(DEADLINE, saved.getValue().getDeadline());
    }

    /**
     * A description of only spaces → saved as null.
     */
    @Test
    void create_blankDescription_savesNull() {
        // Arrange
        Project form = form(PROJECT_NAME, "   ", START, DEADLINE);

        // Act
        service.create(Role.MANAGER, MANAGER_ID, form);

        // Assert
        ArgumentCaptor<Project> saved = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).save(saved.capture());
        assertNull(saved.getValue().getDescription());
    }

    // ---------- name ----------

    /**
     * Name null, empty, spaces or a tab → "Giv projektet et navn." and nothing saved.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void create_missingName_throwsAndSavesNothing(String name) {
        // Arrange
        Project form = form(name, null, START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.create(Role.MANAGER, MANAGER_ID, form));
        assertEquals(ProjectService.NAME_REQUIRED, e.getMessage());
        verify(projectRepository, never()).save(any());
    }

    /**
     * A name of exactly 100 characters → saved.
     */
    @Test
    void create_nameAtMaxLength_isAccepted() {
        // Arrange
        Project form = form("a".repeat(ProjectService.MAX_NAME_LENGTH), null, START, DEADLINE);

        // Act
        service.create(Role.MANAGER, MANAGER_ID, form);

        // Assert
        verify(projectRepository).save(any());
    }

    /**
     * A name of 101 characters → "Navnet må højst være 100 tegn." and nothing saved.
     */
    @Test
    void create_nameOneOverMaxLength_throwsAndSavesNothing() {
        // Arrange
        Project form = form("a".repeat(ProjectService.MAX_NAME_LENGTH + 1), null, START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.create(Role.MANAGER, MANAGER_ID, form));
        assertEquals(ProjectService.NAME_TOO_LONG, e.getMessage());
        verify(projectRepository, never()).save(any());
    }

    // ---------- description ----------

    /**
     * A description of 1001 characters → "Beskrivelsen må højst være 1000 tegn." and nothing saved.
     */
    @Test
    void create_descriptionOneOverMaxLength_throwsAndSavesNothing() {
        // Arrange
        Project form = form(PROJECT_NAME, "a".repeat(ProjectService.MAX_DESCRIPTION_LENGTH + 1), START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.create(Role.MANAGER, MANAGER_ID, form));
        assertEquals(ProjectService.DESCRIPTION_TOO_LONG, e.getMessage());
        verify(projectRepository, never()).save(any());
    }

    // ---------- dates ----------

    /**
     * No start date → "Vælg en startdato." and nothing saved.
     */
    @Test
    void create_missingStartDate_throwsAndSavesNothing() {
        // Arrange
        Project form = form(PROJECT_NAME, null, null, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.create(Role.MANAGER, MANAGER_ID, form));
        assertEquals(ProjectService.START_DATE_REQUIRED, e.getMessage());
        verify(projectRepository, never()).save(any());
    }

    /**
     * No deadline → "Vælg en deadline." and nothing saved.
     */
    @Test
    void create_missingDeadline_throwsAndSavesNothing() {
        // Arrange
        Project form = form(PROJECT_NAME, null, START, null);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.create(Role.MANAGER, MANAGER_ID, form));
        assertEquals(ProjectService.DEADLINE_REQUIRED, e.getMessage());
        verify(projectRepository, never()).save(any());
    }

    /**
     * Deadline one day before the start date → "Deadline kan ikke ligge før startdatoen." and nothing saved.
     */
    @Test
    void create_deadlineOneDayBeforeStart_throwsAndSavesNothing() {
        // Arrange
        Project form = form(PROJECT_NAME, null, START, START.minusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.create(Role.MANAGER, MANAGER_ID, form));
        assertEquals(ProjectService.DEADLINE_BEFORE_START, e.getMessage());
        verify(projectRepository, never()).save(any());
    }

    /**
     * Deadline on the same day as the start date → saved.
     */
    @Test
    void create_deadlineSameDayAsStart_isAccepted() {
        // Arrange
        Project form = form("Endagsprojekt", null, START, START);

        // Act
        service.create(Role.MANAGER, MANAGER_ID, form);

        // Assert
        verify(projectRepository).save(any());
    }

    // ---------- update ----------

    /** The webshop project exists in the database. */
    private void givenProjectExists() {
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
    }

    /** The webshop project has one subproject with the given period. */
    private void givenSubProject(LocalDate start, LocalDate deadline) {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, start, deadline);
        when(subProjectRepository.findSubProjectByProjectId(PROJECT_ID)).thenReturn(List.of(subProject));
    }

    /**
     * An employee tries to update a project → ForbiddenException, and the repository is never touched.
     */
    @Test
    void update_editorIsEmployee_throwsForbiddenAndUpdatesNothing() {
        // Arrange: valid input, so only the role can be the reason
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);
        Project form = form(PROJECT_NAME, null, START, DEADLINE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> service.update(Role.EMPLOYEE, PROJECT_ID, form));
        verifyNoInteractions(projectRepository);
    }

    /**
     * An id no project has → NotFoundException (the 404 page), and nothing is updated.
     */
    @Test
    void update_unknownId_throwsNotFoundAndUpdatesNothing() {
        // Arrange
        when(projectRepository.findById(9999)).thenReturn(Optional.empty());
        Project form = form(PROJECT_NAME, null, START, DEADLINE);

        // Act + Assert
        assertThrows(NotFoundException.class, () -> service.update(Role.MANAGER, 9999, form));
        verify(projectRepository, never()).update(any());
    }

    /**
     * Valid input → trimmed and updated. The id comes from the URL, even if the form holds another one.
     */
    @Test
    void update_validInput_trimsAndUpdatesProjectFromUrl() {
        // Arrange
        givenProjectExists();
        Project form = form("  Nyt navn  ", "  Ny beskrivelse ", START.plusDays(1), DEADLINE.plusDays(1));
        form.setId(9999);

        // Act
        service.update(Role.MANAGER, PROJECT_ID, form);

        // Assert
        ArgumentCaptor<Project> updated = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).update(updated.capture());
        assertEquals(PROJECT_ID, updated.getValue().getId());
        assertEquals("Nyt navn", updated.getValue().getName());
        assertEquals("Ny beskrivelse", updated.getValue().getDescription());
        assertEquals(START.plusDays(1), updated.getValue().getStartDate());
        assertEquals(DEADLINE.plusDays(1), updated.getValue().getDeadline());
    }

    /**
     * The rules from create also apply here: deadline one day before the start date → rejected, and nothing updated.
     */
    @Test
    void update_deadlineOneDayBeforeStart_throwsAndUpdatesNothing() {
        // Arrange
        givenProjectExists();
        Project form = form(PROJECT_NAME, null, START, START.minusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.update(Role.MANAGER, PROJECT_ID, form));
        assertEquals(ProjectService.DEADLINE_BEFORE_START, e.getMessage());
        verify(projectRepository, never()).update(any());
    }

    /**
     * The new start date is one day after a subproject starts → rejected with the subproject's name, and nothing updated.
     */
    @Test
    void update_subProjectStartsOneDayBeforeNewStart_throwsAndUpdatesNothing() {
        // Arrange
        givenProjectExists();
        givenSubProject(START, DEADLINE);
        Project form = form(PROJECT_NAME, null, START.plusDays(1), DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.update(Role.MANAGER, PROJECT_ID, form));
        assertEquals(ProjectService.SUB_PROJECT_OUTSIDE.formatted(DESIGN_SUBPROJECT_NAME), e.getMessage());
        verify(projectRepository, never()).update(any());
    }

    /**
     * The new deadline is one day before a subproject ends → rejected with the subproject's name, and nothing updated.
     */
    @Test
    void update_subProjectEndsOneDayAfterNewDeadline_throwsAndUpdatesNothing() {
        // Arrange
        givenProjectExists();
        givenSubProject(START, DEADLINE);
        Project form = form(PROJECT_NAME, null, START, DEADLINE.minusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.update(Role.MANAGER, PROJECT_ID, form));
        assertEquals(ProjectService.SUB_PROJECT_OUTSIDE.formatted(DESIGN_SUBPROJECT_NAME), e.getMessage());
        verify(projectRepository, never()).update(any());
    }

    /**
     * A subproject with exactly the same period as the project → updated.
     */
    @Test
    void update_samePeriodAsSubProject_isAccepted() {
        // Arrange
        givenProjectExists();
        givenSubProject(START, DEADLINE);

        // Act
        service.update(Role.MANAGER, PROJECT_ID, form(PROJECT_NAME, null, START, DEADLINE));

        // Assert
        verify(projectRepository).update(any());
    }

    // ---------- delete ----------

    /**
     * An employee tries to delete a project → ForbiddenException, and the repository is never touched.
     */
    @Test
    void delete_editorIsEmployee_throwsForbiddenAndDeletesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> service.delete(Role.EMPLOYEE, PROJECT_ID));
        verifyNoInteractions(projectRepository);
    }

    /**
     * An id no project has → NotFoundException (the 404 page), and nothing is deleted.
     */
    @Test
    void delete_unknownId_throwsNotFoundAndDeletesNothing() {
        // Arrange
        when(projectRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class, () -> service.delete(Role.MANAGER, 9999));
        verify(projectRepository, never()).deleteById(anyInt());
    }

    /**
     * A manager deletes an existing project → the role is checked and the project with that id is deleted.
     */
    @Test
    void delete_existingProject_deletesIt() {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        // Act
        service.delete(Role.MANAGER, PROJECT_ID);

        // Assert
        verify(userService).requireManager(Role.MANAGER);
        verify(projectRepository).deleteById(PROJECT_ID);
    }

    // ---------- getProject ----------

    /**
     * An existing id → the project is returned.
     */
    @Test
    void getProject_existingId_returnsProject() {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        // Act
        Project result = service.getProject(PROJECT_ID);

        // Assert
        assertEquals(PROJECT_NAME, result.getName());
    }

    /**
     * An id no project has → NotFoundException (the 404 page).
     */
    @Test
    void getProject_unknownId_throwsNotFound() {
        // Arrange
        when(projectRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class, () -> service.getProject(9999));
    }
}