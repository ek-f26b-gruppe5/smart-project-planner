package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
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
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit tests for TaskService: the repositories and UserService are mocked. */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    /** The design subproject's period in h2init.sql. */
    private static final LocalDate SUB_START = LocalDate.of(2027, 3, 1);
    private static final LocalDate SUB_DEADLINE = LocalDate.of(2027, 3, 20);
    private static final LocalDate INSIDE = LocalDate.of(2027, 3, 10);

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private SubProjectRepository subProjectRepository;

    @Mock
    private UserService userService;   // owns the "only managers" rule; does nothing unless told to throw

    @InjectMocks
    private TaskService taskService;

    /** The design subproject (01.03–20.03) exists, so valid input can be saved. */
    private void givenSubProjectExists() {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, 0, SUB_START, SUB_DEADLINE);
        when(subProjectRepository.findById(DESIGN_SUBPROJECT_ID)).thenReturn(Optional.of(subProject));
    }

    /** A form with valid values; each test changes the one value it is about. */
    private Task validForm() {
        Task form = new Task();
        form.setName(NEW_TASK_NAME);
        form.setHours(12);
        form.setDeadline(INSIDE);
        return form;
    }

    // ---------- valid input ----------

    /**
     * Valid input → saved as a task (no parent) in the subproject from the URL, NOT_STARTED, and the new id returned.
     */
    @Test
    void create_validInput_savesTaskAndReturnsId() {
        // Arrange
        givenSubProjectExists();
        Task form = validForm();
        form.setName("  " + NEW_TASK_NAME + " ");
        form.setDescription("  Kurv og betaling ");
        form.setSubProjectId(999);   // ignored: the subproject comes from the URL
        form.setParentTaskId(5);     // ignored: this story only creates tasks
        when(taskRepository.save(any(Task.class))).thenReturn(42);

        // Act
        int createdId = taskService.create(Role.MANAGER, DESIGN_SUBPROJECT_ID, form);

        // Assert
        assertEquals(42, createdId);
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());
        Task saved = captor.getValue();
        assertNull(saved.getId());
        assertEquals(DESIGN_SUBPROJECT_ID, saved.getSubProjectId());
        assertNull(saved.getParentTaskId());
        assertEquals(NEW_TASK_NAME, saved.getName());
        assertEquals("Kurv og betaling", saved.getDescription());
        assertEquals(12, saved.getHours());
        assertEquals(INSIDE, saved.getDeadline());
        assertEquals(SubProjectStatus.NOT_STARTED, saved.getStatus());
    }

    /**
     * An empty description → saved as null, not as an empty text.
     */
    @Test
    void create_blankDescription_savesNull() {
        // Arrange
        givenSubProjectExists();
        Task form = validForm();
        form.setDescription("   ");

        // Act
        taskService.create(Role.MANAGER, DESIGN_SUBPROJECT_ID, form);

        // Assert
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());
        assertNull(captor.getValue().getDescription());
    }

    /**
     * 0 hours → accepted (the lowest allowed value).
     */
    @Test
    void create_zeroHours_isAccepted() {
        // Arrange
        givenSubProjectExists();
        Task form = validForm();
        form.setHours(0);

        // Act
        taskService.create(Role.MANAGER, DESIGN_SUBPROJECT_ID, form);

        // Assert
        verify(taskRepository).save(any());
    }

    /**
     * A deadline on the subproject's first or last day → accepted, because both ends are inside the period.
     */
    @ParameterizedTest
    @ValueSource(strings = {"2027-03-01", "2027-03-20"})
    void create_deadlineOnSubProjectBoundary_isAccepted(String deadline) {
        // Arrange
        givenSubProjectExists();
        Task form = validForm();
        form.setDeadline(LocalDate.parse(deadline));

        // Act
        taskService.create(Role.MANAGER, DESIGN_SUBPROJECT_ID, form);

        // Assert
        verify(taskRepository).save(any());
    }

    // ---------- access ----------

    /**
     * An employee tries to create a task → ForbiddenException, and nothing is looked up or saved.
     */
    @Test
    void create_creatorIsEmployee_throwsForbiddenAndSavesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> taskService.create(Role.EMPLOYEE, DESIGN_SUBPROJECT_ID, validForm()));
        verifyNoInteractions(subProjectRepository, taskRepository);
    }

    // ---------- invalid input ----------

    /**
     * Name null, empty, spaces or a tab → "Giv opgaven et navn." and nothing saved.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void create_blankName_throwsAndSavesNothing(String name) {
        // Arrange
        Task form = validForm();
        form.setName(name);

        // Act + Assert
        assertInvalid(form, TaskService.NAME_REQUIRED);
    }

    /**
     * A name of 101 characters → "Navnet må højst være 100 tegn." and nothing saved.
     */
    @Test
    void create_nameTooLong_throwsAndSavesNothing() {
        // Arrange
        Task form = validForm();
        form.setName("a".repeat(TaskService.MAX_NAME_LENGTH + 1));

        // Act + Assert
        assertInvalid(form, TaskService.NAME_TOO_LONG);
    }

    /**
     * A description of 1001 characters → "Beskrivelsen må højst være 1000 tegn." and nothing saved.
     */
    @Test
    void create_descriptionTooLong_throwsAndSavesNothing() {
        // Arrange
        Task form = validForm();
        form.setDescription("a".repeat(TaskService.MAX_DESCRIPTION_LENGTH + 1));

        // Act + Assert
        assertInvalid(form, TaskService.DESCRIPTION_TOO_LONG);
    }

    /**
     * No hours → "Angiv det estimerede antal timer." and nothing saved.
     */
    @Test
    void create_noHours_throwsAndSavesNothing() {
        // Arrange
        Task form = validForm();
        form.setHours(null);

        // Act + Assert
        assertInvalid(form, TaskService.HOURS_REQUIRED);
    }

    /**
     * -1 hours → "Timerne kan ikke være negative." and nothing saved.
     */
    @Test
    void create_negativeHours_throwsAndSavesNothing() {
        // Arrange
        Task form = validForm();
        form.setHours(-1);

        // Act + Assert
        assertInvalid(form, TaskService.HOURS_NEGATIVE);
    }

    /**
     * No deadline → "Vælg en deadline." and nothing saved.
     */
    @Test
    void create_noDeadline_throwsAndSavesNothing() {
        // Arrange
        Task form = validForm();
        form.setDeadline(null);

        // Act + Assert
        assertInvalid(form, TaskService.DEADLINE_REQUIRED);
    }

    /**
     * A deadline the day before the subproject starts or the day after it ends → rejected and nothing saved.
     */
    @ParameterizedTest
    @ValueSource(strings = {"2027-02-28", "2027-03-21"})
    void create_deadlineOutsideSubProject_throwsAndSavesNothing(String deadline) {
        // Arrange
        givenSubProjectExists();
        Task form = validForm();
        form.setDeadline(LocalDate.parse(deadline));

        // Act + Assert
        assertInvalid(form, TaskService.DEADLINE_OUTSIDE_SUB_PROJECT);
    }

    /**
     * A subproject that doesn't exist → NotFoundException and nothing saved.
     */
    @Test
    void create_unknownSubProject_throwsNotFoundAndSavesNothing() {
        // Arrange
        when(subProjectRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class, () -> taskService.create(Role.MANAGER, 9999, validForm()));
        verify(taskRepository, never()).save(any());
    }

    /** Creating the form as a manager throws InvalidInputException with the message, and nothing is saved. */
    private void assertInvalid(Task form, String expectedMessage) {
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.create(Role.MANAGER, DESIGN_SUBPROJECT_ID, form));
        assertEquals(expectedMessage, e.getMessage());
        verify(taskRepository, never()).save(any());
    }
}
