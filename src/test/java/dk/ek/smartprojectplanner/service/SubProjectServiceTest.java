package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.repository.ProjectRepository;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit tests for SubProjectService: both repositories are mocked. */
@ExtendWith(MockitoExtension.class)
class SubProjectServiceTest {

    @Mock
    private SubProjectRepository subProjectRepository;

    @Mock
    private ProjectRepository projectRepository;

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
        int createdId = subProjectService.create(subProject);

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
        int id = subProjectService.create(subProject);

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
        subProjectService.create(subProject);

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
        subProjectService.create(subProject);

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
        assertThrows(InvalidInputException.class, () -> subProjectService.create(subProject));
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
                () -> subProjectService.create(subProject));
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
                () -> subProjectService.create(subProject));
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
                () -> subProjectService.create(subProject));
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
        subProjectService.create(subProject);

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
                () -> subProjectService.create(subProject));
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
                () -> subProjectService.create(subProject));
        assertEquals(SubProjectService.DEADLINE_AFTER_PROJECT, e.getMessage());
        verify(subProjectRepository, never()).save(any());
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
