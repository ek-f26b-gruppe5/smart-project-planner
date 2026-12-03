package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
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
     * A name with spaces around it → trimmed before saving; the chosen status is kept, and the new id returned.
     */
    @Test
    void create_nameWithSpaces_trimsBeforeSaving() {
        // Arrange
        when(subProjectRepository.save(any())).thenReturn(1);
        SubProject subProject = new SubProject(null, PROJECT_ID, "  " + NEW_SUBPROJECT_NAME + " ", SubProjectStatus.IN_PROGRESS,
                5, START, DEADLINE);

        // Act
        int id = subProjectService.create(subProject);

        // Assert
        assertEquals(1, id);
        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).save(saved.capture());
        assertEquals(PROJECT_ID, saved.getValue().getProjectId());
        assertEquals(NEW_SUBPROJECT_NAME, saved.getValue().getName());
        assertEquals(SubProjectStatus.IN_PROGRESS, saved.getValue().getStatus());
        assertEquals(5, saved.getValue().getHours());
    }

    /**
     * No status chosen → saved as NOT_STARTED.
     */
    @Test
    void create_noStatus_savesNotStarted() {
        // Arrange: valid input, no status set
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NEW_SUBPROJECT_NAME);
        subProject.setHours(1);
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
        String name = "  " + "a".repeat(SubProjectService.MAX_NAME_LENGTH) + "  ";
        SubProject subProject = new SubProject(null, PROJECT_ID, name, null, HOURS, START, DEADLINE);

        // Act
        subProjectService.create(subProject);

        // Assert
        verify(subProjectRepository).save(any());
    }

    /**
     * 0 hours → accepted (the lowest allowed value).
     */
    @Test
    void create_zeroHours_isAccepted() {
        // Arrange
        SubProject subProject = new SubProject(null, PROJECT_ID, NEW_SUBPROJECT_NAME, null, 0, START, DEADLINE);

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
        SubProject subProject = new SubProject(null, projectId, NEW_SUBPROJECT_NAME, null, HOURS, START, DEADLINE);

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
        SubProject subProject = new SubProject(null, PROJECT_ID, name, null, HOURS, START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(subProject));
        assertEquals(SubProjectService.NAME_TOO_LONG, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * No hours → "Angiv antal arbejdstimer" and nothing saved (it used to crash with a NullPointerException).
     */
    @Test
    void create_hoursMissing_throwsAndSavesNothing() {
        // Arrange: everything valid except the hours
        SubProject subProject = new SubProject(null, PROJECT_ID, NEW_SUBPROJECT_NAME, null, null, START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(subProject));
        assertEquals(SubProjectService.HOURS_REQUIRED, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * -1 hours → "Arbejdstimer må IKKE være negative" and nothing saved.
     */
    @Test
    void create_negativeHours_throwsAndSavesNothing() {
        // Arrange: everything valid except the hours are one under the limit
        SubProject subProject = new SubProject(null, PROJECT_ID, NEW_SUBPROJECT_NAME, null, -1, START, DEADLINE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(subProject));
        assertEquals(SubProjectService.HOURS_NEGATIVE, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }
}
