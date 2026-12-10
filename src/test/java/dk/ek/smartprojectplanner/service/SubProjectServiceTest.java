package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.repository.ProjectRepository;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit tests for SubProjectService: the repositories are mocked. */
@ExtendWith(MockitoExtension.class)
class SubProjectServiceTest {

    @Mock
    private SubProjectRepository subProjectRepository;

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private UserService userService;

    @InjectMocks
    private SubProjectService subProjectService;

    /** The webshop project (START to DEADLINE) exists, so valid input can be saved. */
    private void givenProjectExists() {
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
    }

    // ---------- valid input ----------

    /**
     * Valid input → saved with the given values, and the new id returned.
     */
    @Test
    void create_validInput_savesWithExpectedValuesAndReturnsId() {
        // Arrange
        givenProjectExists();
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NEW_SUBPROJECT_NAME);
        subProject.setStartDate(START);
        subProject.setDeadline(DEADLINE);
        when(subProjectRepository.save(any(SubProject.class))).thenReturn(42);

        // Act
        int createdId = subProjectService.create(Role.MANAGER, subProject);

        // Assert
        assertEquals(42, createdId);
        ArgumentCaptor<SubProject> captor = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).save(captor.capture());
        SubProject saved = captor.getValue();
        assertEquals(PROJECT_ID, saved.getProjectId());
        assertEquals(NEW_SUBPROJECT_NAME, saved.getName());
        assertEquals(START, saved.getStartDate());
        assertEquals(DEADLINE, saved.getDeadline());
    }

    /**
     * A name with spaces around it → trimmed before saving; the chosen status is kept, and the new id returned.
     */
    @Test
    void create_nameWithSpaces_trimsBeforeSaving() {
        // Arrange
        givenProjectExists();
        when(subProjectRepository.save(any())).thenReturn(1);
        SubProject subProject = new SubProject(null, PROJECT_ID, "  " + NEW_SUBPROJECT_NAME + " ", SubProjectStatus.IN_PROGRESS,
                START, DEADLINE);

        // Act
        int id = subProjectService.create(Role.MANAGER, subProject);

        // Assert
        assertEquals(1, id);
        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).save(saved.capture());
        assertEquals(PROJECT_ID, saved.getValue().getProjectId());
        assertEquals(NEW_SUBPROJECT_NAME, saved.getValue().getName());
        assertEquals(SubProjectStatus.IN_PROGRESS, saved.getValue().getStatus());
    }

    /**
     * No status chosen → saved as NOT_STARTED.
     */
    @Test
    void create_noStatus_savesNotStarted() {
        // Arrange: valid input, no status set
        givenProjectExists();
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NEW_SUBPROJECT_NAME);
        subProject.setStartDate(START);
        subProject.setDeadline(DEADLINE);

        // Act
        subProjectService.create(Role.MANAGER, subProject);

        // Assert
        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).save(saved.capture());
        assertEquals(SubProjectStatus.NOT_STARTED, saved.getValue().getStatus());
    }

    /**
     * A name of 100 characters with spaces around it → accepted, because the length is checked after trimming.
     */
    @Test
    void create_nameAtMaxLengthWithSpaces_isAccepted() {
        // Arrange: 100 characters once trimmed, 104 before
        givenProjectExists();
        String name = "  " + "a".repeat(SubProjectService.MAX_NAME_LENGTH) + "  ";
        SubProject subProject = new SubProject(null, PROJECT_ID, name, null, START, DEADLINE);

        // Act
        subProjectService.create(Role.MANAGER, subProject);

        // Assert
        verify(subProjectRepository).save(any());
    }

    // ---------- invalid input ----------

    /**
     * Name null, empty, spaces or a tab → InvalidInputException and nothing saved.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void create_blankName_throwsInvalidInputAndSavesNothing(String name) {
        // Arrange: everything valid except the name
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(name);

        // Act + Assert
        assertThrows(InvalidInputException.class, () -> subProjectService.create(Role.MANAGER, subProject));
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * Project id null, 0 or -1 → "Under projekt SKAL have id fra forældre projekt" and nothing saved.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void create_invalidProjectId_throwsAndSavesNothing(Integer projectId) {
        // Arrange: everything valid except the project id
        SubProject subProject = new SubProject(null, projectId, NEW_SUBPROJECT_NAME, null, START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(Role.MANAGER, subProject));
        assertEquals(SubProjectService.PROJECT_ID_REQUIRED, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * A name of 101 characters → "Navn må højst være 100 karakter" and nothing saved.
     */
    @Test
    void create_nameOneOverMaxLength_throwsAndSavesNothing() {
        // Arrange: everything valid except the name is one character too long
        String name = "a".repeat(SubProjectService.MAX_NAME_LENGTH + 1);
        SubProject subProject = new SubProject(null, PROJECT_ID, name, null, START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(Role.MANAGER, subProject));
        assertEquals(SubProjectService.NAME_TOO_LONG, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    // ---------- the parent project ----------

    /**
     * A project id no project has → "Projektet findes ikke" (NotFoundException) and nothing saved.
     */
    @Test
    void create_projectNotFound_throwsNotFoundAndSavesNothing() {
        // Arrange: valid input, but no project has id 9999
        when(projectRepository.findById(9999)).thenReturn(Optional.empty());
        SubProject subProject = new SubProject(null, 9999, NEW_SUBPROJECT_NAME, null, START, DEADLINE);

        // Act + Assert
        NotFoundException e = assertThrows(NotFoundException.class,
                () -> subProjectService.create(Role.MANAGER, subProject));
        assertEquals(SubProjectService.PROJECT_NOT_FOUND, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * Exactly the project's period (same start, same deadline) → accepted.
     */
    @Test
    void create_sameDatesAsProject_isAccepted() {
        // Arrange
        givenProjectExists();
        SubProject subProject = new SubProject(null, PROJECT_ID, NEW_SUBPROJECT_NAME, null, START, DEADLINE);

        // Act
        subProjectService.create(Role.MANAGER, subProject);

        // Assert
        verify(subProjectRepository).save(any());
    }

    /**
     * Starts one day before the project → "Delprojektet kan ikke starte før projektet." and nothing saved.
     */
    @Test
    void create_startOneDayBeforeProject_throwsAndSavesNothing() {
        // Arrange
        givenProjectExists();
        SubProject subProject = new SubProject(null, PROJECT_ID, NEW_SUBPROJECT_NAME, null,
                START.minusDays(1), DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(Role.MANAGER, subProject));
        assertEquals(SubProjectService.START_BEFORE_PROJECT, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * Ends one day after the project's deadline → "Delprojektet kan ikke slutte efter projektets deadline." and nothing saved.
     */
    @Test
    void create_deadlineOneDayAfterProject_throwsAndSavesNothing() {
        // Arrange
        givenProjectExists();
        SubProject subProject = new SubProject(null, PROJECT_ID, NEW_SUBPROJECT_NAME, null,
                START, DEADLINE.plusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(Role.MANAGER, subProject));
        assertEquals(SubProjectService.DEADLINE_AFTER_PROJECT, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    // ---------- update ----------

    /** The design subproject exists in the webshop project, and its status is IN_PROGRESS. */
    private void givenSubProjectExists() {
        SubProject existing = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.IN_PROGRESS, START, DEADLINE);
        when(subProjectRepository.findById(DESIGN_SUBPROJECT_ID)).thenReturn(Optional.of(existing));
    }

    /** The design subproject has one task with the given deadline. */
    private void givenTaskWithDeadline(LocalDate deadline) {
        Task task = new Task(1, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 16, deadline,
                SubProjectStatus.NOT_STARTED);
        when(taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID)).thenReturn(List.of(task));
    }

    /** Builds a subproject the way the form would send it. */
    private static SubProject form(String name, SubProjectStatus status, LocalDate start, LocalDate deadline) {
        return new SubProject(null, null, name, status, start, deadline);
    }

    /**
     * An id no subproject has → NotFoundException (the 404 page), and nothing is updated.
     */
    @Test
    void update_unknownId_throwsNotFoundAndUpdatesNothing() {
        // Arrange
        when(subProjectRepository.findById(9999)).thenReturn(Optional.empty());
        SubProject form = form(NEW_SUBPROJECT_NAME, SubProjectStatus.DONE, START, DEADLINE);

        // Act + Assert
        assertThrows(NotFoundException.class, () -> subProjectService.update(Role.MANAGER, 9999, form));
        verify(subProjectRepository, never()).update(any());
    }

    /**
     * Valid input → trimmed and updated. The id and the project are kept, even if the form holds others.
     */
    @Test
    void update_validInput_trimsAndKeepsIdAndProject() {
        // Arrange
        givenProjectExists();
        givenSubProjectExists();
        SubProject form = form("  Nyt navn ", SubProjectStatus.DONE, START.plusDays(1), DEADLINE.minusDays(1));
        form.setId(9999);
        form.setProjectId(9999);

        // Act
        subProjectService.update(Role.MANAGER, DESIGN_SUBPROJECT_ID, form);

        // Assert
        ArgumentCaptor<SubProject> captor = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).update(captor.capture());
        SubProject updated = captor.getValue();
        assertEquals(DESIGN_SUBPROJECT_ID, updated.getId());
        assertEquals(PROJECT_ID, updated.getProjectId());
        assertEquals("Nyt navn", updated.getName());
        assertEquals(SubProjectStatus.DONE, updated.getStatus());
        assertEquals(START.plusDays(1), updated.getStartDate());
        assertEquals(DEADLINE.minusDays(1), updated.getDeadline());
    }

    /**
     * No status chosen → the old status is kept, not reset to NOT_STARTED.
     */
    @Test
    void update_noStatus_keepsOldStatus() {
        // Arrange
        givenProjectExists();
        givenSubProjectExists();

        // Act
        subProjectService.update(Role.MANAGER, DESIGN_SUBPROJECT_ID, form(NEW_SUBPROJECT_NAME, null, START, DEADLINE));

        // Assert
        ArgumentCaptor<SubProject> updated = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).update(updated.capture());
        assertEquals(SubProjectStatus.IN_PROGRESS, updated.getValue().getStatus());
    }

    /**
     * The rules from create also apply here: deadline one day before the start date → rejected, and nothing updated.
     */
    @Test
    void update_deadlineOneDayBeforeStart_throwsAndUpdatesNothing() {
        // Arrange
        givenSubProjectExists();
        SubProject form = form(NEW_SUBPROJECT_NAME, SubProjectStatus.DONE, START, START.minusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.update(Role.MANAGER, DESIGN_SUBPROJECT_ID, form));
        assertEquals(SubProjectService.DEADLINE_BEFORE_START, e.getMessage());
        verify(subProjectRepository, never()).update(any());
    }

    /**
     * The new deadline is one day after the project's → rejected, and nothing updated.
     */
    @Test
    void update_deadlineOneDayAfterProject_throwsAndUpdatesNothing() {
        // Arrange
        givenProjectExists();
        givenSubProjectExists();
        SubProject form = form(NEW_SUBPROJECT_NAME, SubProjectStatus.DONE, START, DEADLINE.plusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.update(Role.MANAGER, DESIGN_SUBPROJECT_ID, form));
        assertEquals(SubProjectService.DEADLINE_AFTER_PROJECT, e.getMessage());
        verify(subProjectRepository, never()).update(any());
    }

    /**
     * The new start date is one day after a task's deadline → rejected with the task's name, and nothing updated.
     */
    @Test
    void update_taskDeadlineOneDayBeforeNewStart_throwsAndUpdatesNothing() {
        // Arrange
        givenProjectExists();
        givenSubProjectExists();
        givenTaskWithDeadline(START);
        SubProject form = form(NEW_SUBPROJECT_NAME, SubProjectStatus.DONE, START.plusDays(1), DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.update(Role.MANAGER, DESIGN_SUBPROJECT_ID, form));
        assertEquals(SubProjectService.TASK_OUTSIDE.formatted(SKETCH_TASK_NAME), e.getMessage());
        verify(subProjectRepository, never()).update(any());
    }

    /**
     * The new deadline is one day before a task's deadline → rejected with the task's name, and nothing updated.
     */
    @Test
    void update_taskDeadlineOneDayAfterNewDeadline_throwsAndUpdatesNothing() {
        // Arrange
        givenProjectExists();
        givenSubProjectExists();
        givenTaskWithDeadline(DEADLINE);
        SubProject form = form(NEW_SUBPROJECT_NAME, SubProjectStatus.DONE, START, DEADLINE.minusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.update(Role.MANAGER, DESIGN_SUBPROJECT_ID, form));
        assertEquals(SubProjectService.TASK_OUTSIDE.formatted(SKETCH_TASK_NAME), e.getMessage());
        verify(subProjectRepository, never()).update(any());
    }

    /**
     * A task with its deadline on the subproject's new deadline → updated.
     */
    @Test
    void update_taskDeadlineSameDayAsNewDeadline_isAccepted() {
        // Arrange
        givenProjectExists();
        givenSubProjectExists();
        givenTaskWithDeadline(DEADLINE.minusDays(1));

        // Act
        subProjectService.update(Role.MANAGER, DESIGN_SUBPROJECT_ID,
                form(NEW_SUBPROJECT_NAME, SubProjectStatus.DONE, START, DEADLINE.minusDays(1)));

        // Assert
        verify(subProjectRepository).update(any());
    }

    // ---------- role ----------

    /**
     * An employee tries to create a subproject → ForbiddenException, and no repository is touched.
     */
    @Test
    void create_creatorIsEmployee_throwsForbiddenAndSavesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);
        SubProject subProject = form(NEW_SUBPROJECT_NAME, null, START, DEADLINE);
        subProject.setProjectId(PROJECT_ID);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> subProjectService.create(Role.EMPLOYEE, subProject));
        verifyNoInteractions(subProjectRepository, projectRepository);
    }

    /**
     * An employee tries to update a subproject → ForbiddenException, and no repository is touched.
     */
    @Test
    void update_editorIsEmployee_throwsForbiddenAndUpdatesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);
        SubProject form = form(NEW_SUBPROJECT_NAME, SubProjectStatus.DONE, START, DEADLINE);

        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> subProjectService.update(Role.EMPLOYEE, DESIGN_SUBPROJECT_ID, form));
        verifyNoInteractions(subProjectRepository, projectRepository, taskRepository);
    }

    // ---------- delete ----------

    /**
     * An employee tries to delete a subproject → ForbiddenException, and no repository is touched.
     */
    @Test
    void delete_editorIsEmployee_throwsForbiddenAndDeletesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> subProjectService.delete(Role.EMPLOYEE, DESIGN_SUBPROJECT_ID));
        verifyNoInteractions(subProjectRepository, projectRepository, taskRepository);
    }

    /**
     * An id no subproject has → NotFoundException (the 404 page), and nothing is deleted.
     */
    @Test
    void delete_unknownId_throwsNotFoundAndDeletesNothing() {
        // Arrange
        when(subProjectRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class, () -> subProjectService.delete(Role.MANAGER, 9999));
        verify(subProjectRepository, never()).deleteById(anyInt());
    }

    /**
     * A manager deletes an existing subproject → the role is checked and the subproject with that id is deleted.
     */
    @Test
    void delete_existingSubProject_deletesIt() {
        // Arrange
        givenSubProjectExists();

        // Act
        subProjectService.delete(Role.MANAGER, DESIGN_SUBPROJECT_ID);

        // Assert
        verify(userService).requireManager(Role.MANAGER);
        verify(subProjectRepository).deleteById(DESIGN_SUBPROJECT_ID);
    }

    // ---------- getSubProjects ----------

    /**
     * The project has subprojects → they are returned as the repository gives them.
     */
    @Test
    void getSubProjects_projectHasSubProjects_returnsThem() {
        // Arrange
        List<SubProject> subProjects = new ArrayList<>();
        subProjects.add(new SubProject(1, PROJECT_ID, DESIGN_SUBPROJECT_NAME, SubProjectStatus.NOT_STARTED, START, DEADLINE));
        when(subProjectRepository.findSubProjectByProjectId(PROJECT_ID)).thenReturn(subProjects);

        // Act
        List<SubProject> result = subProjectService.getSubProjects(PROJECT_ID);

        // Assert
        assertEquals(1, result.size());
        assertEquals(DESIGN_SUBPROJECT_NAME, result.get(0).getName());
    }

    /**
     * The project has no subprojects → an empty list.
     */
    @Test
    void getSubProjects_noSubProjects_returnsEmptyList() {
        // Arrange
        when(subProjectRepository.findSubProjectByProjectId(PROJECT_ID)).thenReturn(new ArrayList<>());

        // Act
        List<SubProject> result = subProjectService.getSubProjects(PROJECT_ID);

        // Assert
        assertTrue(result.isEmpty());
    }
}