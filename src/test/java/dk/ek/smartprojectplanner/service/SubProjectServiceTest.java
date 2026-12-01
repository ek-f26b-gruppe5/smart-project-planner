package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.SubProject;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit tests for SubProjectService: the repository is mocked. */
@ExtendWith(MockitoExtension.class)
class SubProjectServiceTest {

    private static final Integer PROJECT_ID = 1;
    private static final String NAME = "Under_Projekt_Test";
    private static final String STATUS = "STATUS: Begyndt";
    private static final Integer WORKING_HOURS = 8;
    private static final LocalDate START = LocalDate.of(2027, 3, 1);
    private static final LocalDate DEADLINE = LocalDate.of(2027, 5, 28);

    @Mock
    private SubProjectRepository subProjectRepository;

    @Mock
    private ProjectRepository projectRepository;

    @InjectMocks
    private SubProjectService subProjectService;

    //we dont have find project by id, only find project by manger_id, so using that for testing, refactor for find by project_id if added

    /**
     * Test of name being null, empty, whitespace og tab
     * @param name
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void create_blankName_throwsInvalidInputAndSavesNothing(String name) {
        // Arrange
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(name);

        // Act + Assert
        assertThrows(InvalidInputException.class, () -> subProjectService.create(subProject));
        verify(subProjectRepository, never()).save(any());
    }

    /**
     * A status of only whitespace, saved as null.
     */
    @Test
    void create_blankStatus_savesNull() {

        // Arrange
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NAME);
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

    /**
     * Test of saving new SubProject; does trimming and returning id from sql table
     */
    @Test
    void create_subProject_test_noNameException() {

        //Arrange
        when(subProjectRepository.save(any())).thenReturn(1);

        // Act
        int id = subProjectService.create(new SubProject(null,1," test subproject "," Working ",5,START,DEADLINE));

        // Assert
        assertEquals(1, id);
        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectRepository).save(saved.capture());
        assertEquals(1, saved.getValue().getProjectId());
        assertEquals("test subproject", saved.getValue().getName());
        assertEquals("Working", saved.getValue().getStatus());
        assertEquals(5, saved.getValue().getHours());

    }


    /** Test for creating a subproject with no parent-project found*/
    @Test
    void create_projectNotFound_throwsNotFoundAndSavesNothing() {
        // Arrange
        SubProject subProject = new SubProject();
        subProject.setProjectId(0);
        subProject.setName(NAME);


        // Act + Assert
        assertThrows(NotFoundException.class, () -> subProjectService.create(subProject));
        verify(subProjectRepository, never()).save(any(SubProject.class));
    }

    /** Test for creating and returning value of different parts of a subprojects
     *
     */
    @Test
    void create_validInput_savesWithExpectedValuesAndReturnsId() {
        // Arrange
        SubProject subProject = new SubProject();
        subProject.setProjectId(PROJECT_ID);
        subProject.setName(NAME);
        subProject.setHours(WORKING_HOURS);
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
        assertEquals(NAME, saved.getName());
        assertEquals(WORKING_HOURS, saved.getHours());
        assertEquals(START, saved.getStartDate());
        assertEquals(DEADLINE, saved.getDeadline());
    }

    /**
     * Test creating subProject with Null, Empty, 0 or -1 as ProjectId, which is not allowed
     * @param projectId
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void create_invalidProjectId_throwsAndSavesNothing(Integer projectId) {

        // Arrange
        SubProject subProject = new SubProject();
        subProject.setProjectId(projectId);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> subProjectService.create(subProject));
        assertEquals(SubProjectService.NAME_REQUIRED, e.getMessage());
        verify(subProjectRepository, never()).save(any());
    }
}