package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.SubProject;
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

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit tests for SubProjectService: the repository is mocked. */
@ExtendWith(MockitoExtension.class)
class SubProjectServiceTest {

    private static final int HOURS = 8;

    @Mock
    private SubProjectRepository subProjectRepository;

    @InjectMocks
    private SubProjectService subProjectService;

    // ---------- valid input ----------

    /**
     * Valid input → saved with the given values, and the new id returned.
     */
    @Test
    void create_validInput_savesWithExpectedValuesAndReturnsId() {
        // Arrange
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NEW_SUBPROJECT_NAME);
        subProject.setHours(HOURS);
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
        assertEquals(HOURS, saved.getHours());
        assertEquals(START, saved.getStartDate());
        assertEquals(DEADLINE, saved.getDeadline());
    }

    /**
     * Name and status with spaces around them → trimmed before saving, and the new id returned.
     */
    @Test
    void create_textWithSpaces_trimsBeforeSaving() {
        // Arrange
        when(subProjectRepository.save(any())).thenReturn(1);
        SubProject subProject = new SubProject(null, PROJECT_ID, "  " + NEW_SUBPROJECT_NAME + " ", " IN_PROGRESS ",
                5, START, DEADLINE);

        // Act
        int id = subProjectService.create(subProject);

        // Assert
        assertEquals(1, id);
        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).save(saved.capture());
        assertEquals(PROJECT_ID, saved.getValue().getProjectId());
        assertEquals(NEW_SUBPROJECT_NAME, saved.getValue().getName());
        assertEquals("IN_PROGRESS", saved.getValue().getStatus());
        assertEquals(5, saved.getValue().getHours());
    }

    /**
     * A status of only spaces → saved as null.
     */
    @Test
    void create_blankStatus_savesNull() {
        // Arrange
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NEW_SUBPROJECT_NAME);
        subProject.setStatus("   ");
        subProject.setHours(1);
        subProject.setStartDate(START);
        subProject.setDeadline(DEADLINE);

        // Act
        subProjectService.create(subProject);

        // Assert
        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).save(saved.capture());
        assertNull(saved.getValue().getStatus());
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
     * Project id null, 0 or -1 (and no name) → InvalidInputException with the name message, and nothing saved.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void create_invalidProjectId_throwsAndSavesNothing(Integer projectId) {
        // Arrange: only the project id is set
        SubProject subProject = new SubProject();
        subProject.setProjectId(projectId);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(subProject));
        assertEquals(SubProjectService.NAME_REQUIRED, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * The parent project doesn't exist → NotFoundException and nothing saved.
     */
    @Test
    void create_projectNotFound_throwsNotFoundAndSavesNothing() {
        // Arrange: a name, but a project id no project has
        SubProject subProject = new SubProject();
        subProject.setProjectId(0);
        subProject.setName(NEW_SUBPROJECT_NAME);

        // Act + Assert
        assertThrows(NotFoundException.class, () -> subProjectService.create(subProject));
        verify(subProjectRepository, never()).save(any(SubProject.class));
    }
}
