package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.DailyNeed;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.ProjectSummary;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectOverview;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.TaskOverview;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** Unit tests for TaskService: the repositories and UserService are mocked. */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    /** The design subproject's period in h2init.sql. */
    private static final LocalDate SUB_START = LocalDate.of(2027, 3, 1);
    private static final LocalDate SUB_DEADLINE = LocalDate.of(2027, 3, 20);
    private static final LocalDate INSIDE = LocalDate.of(2027, 3, 10);

    /** Task 1 in h2init.sql, "Skitser af checkout-flow": 16 hours, deadline 10.03. */
    private static final int PARENT_TASK_ID = 1;
    private static final LocalDate PARENT_DEADLINE = LocalDate.of(2027, 3, 10);
    private static final LocalDate BEFORE_PARENT_DEADLINE = LocalDate.of(2027, 3, 5);

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private SubProjectRepository subProjectRepository;

    @Mock
    private UserService userService;   // owns the "only managers" rule; does nothing unless told to throw

    @Mock
    private TaskAssignmentRepository taskAssignmentRepository;

    @Mock
    private DailyNeedCalculator dailyNeedCalculator;   // returns null unless a test stubs it

    @InjectMocks
    private TaskService taskService;

    /** The design subproject (01.03–20.03) exists, so valid input can be saved. */
    private void givenSubProjectExists() {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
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

    // =====================================================================
    // US6: subtasks and effective hours
    // =====================================================================

    /** Task 1, "Skitser af checkout-flow": a task (no parent) with 16 hours and deadline 10.03. */
    private Task parentTask() {
        return new Task(PARENT_TASK_ID, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null,
                16, PARENT_DEADLINE, SubProjectStatus.NOT_STARTED);
    }

    /** A subtask of task 1 with the given id and hours. */
    private Task subtask(int id, int hours) {
        return new Task(id, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, "Delopgave " + id, null,
                hours, BEFORE_PARENT_DEADLINE, SubProjectStatus.NOT_STARTED);
    }

    /** Task 1 exists, and so does its subproject, so a valid subtask can be saved. */
    private void givenParentTaskExists() {
        when(taskRepository.findById(PARENT_TASK_ID)).thenReturn(Optional.of(parentTask()));
        givenSubProjectExists();
    }

    /** A subtask form with valid values: the deadline lies before the parent's. */
    private Task validSubtaskForm() {
        Task form = validForm();
        form.setDeadline(BEFORE_PARENT_DEADLINE);
        return form;
    }

    // ---------- update ----------

    private static final int EDIT_TASK_ID = 5;
    private static final int EDIT_SUBTASK_ID = 6;

    /** Task 5 exists in the design subproject: a task (no parent), 8 hours, in progress. */
    private void givenTaskToEditExists() {
        Task task = new Task(EDIT_TASK_ID, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 8, INSIDE,
                SubProjectStatus.IN_PROGRESS);
        when(taskRepository.findById(EDIT_TASK_ID)).thenReturn(Optional.of(task));
    }

    /** Subtask 6 of task 1 exists, and so does task 1 (deadline 10.03) and the design subproject. */
    private void givenSubtaskToEditExists() {
        Task subtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, NEW_TASK_NAME, null, 4,
                BEFORE_PARENT_DEADLINE, SubProjectStatus.NOT_STARTED);
        when(taskRepository.findById(EDIT_SUBTASK_ID)).thenReturn(Optional.of(subtask));
        givenParentTaskExists();
    }

    /** Task 5 has one subtask with the given deadline. */
    private void givenTaskHasSubtaskWithDeadline(LocalDate deadline) {
        Task subtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, EDIT_TASK_ID, NEW_TASK_NAME, null, 4,
                deadline, SubProjectStatus.NOT_STARTED);
        when(taskRepository.findByParentTaskId(EDIT_TASK_ID)).thenReturn(List.of(subtask));
    }

    /**
     * An employee tries to update a task → ForbiddenException, and the repository is never touched.
     */
    @Test
    void update_editorIsEmployee_throwsForbiddenAndUpdatesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> taskService.update(Role.EMPLOYEE, EDIT_TASK_ID, validForm()));
        verifyNoInteractions(taskRepository);
    }

    /**
     * An id no task has → NotFoundException (the 404 page), and nothing is updated.
     */
    @Test
    void update_unknownId_throwsNotFoundAndUpdatesNothing() {
        // Arrange
        when(taskRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class, () -> taskService.update(Role.MANAGER, 9999, validForm()));
        verify(taskRepository, never()).update(any());
    }

    /**
     * Valid input → trimmed and updated with the chosen status. Id, subproject and parent are kept,
     * even if the form holds others.
     */
    @Test
    void update_validTask_trimsAndKeepsIdSubProjectAndParent() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        Task form = validForm();
        form.setName("  Nyt navn ");
        form.setStatus(SubProjectStatus.DONE);
        form.setId(9999);
        form.setSubProjectId(9999);
        form.setParentTaskId(9999);

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, form);

        // Assert
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(captor.capture());
        Task updated = captor.getValue();
        assertEquals(EDIT_TASK_ID, updated.getId());
        assertEquals(DESIGN_SUBPROJECT_ID, updated.getSubProjectId());
        assertNull(updated.getParentTaskId());
        assertEquals("Nyt navn", updated.getName());
        assertEquals(12, updated.getHours());
        assertEquals(INSIDE, updated.getDeadline());
        assertEquals(SubProjectStatus.DONE, updated.getStatus());
    }

    /**
     * No status in the form → the old status is kept, not reset to NOT_STARTED.
     */
    @Test
    void update_noStatus_keepsOldStatus() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, validForm());

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(SubProjectStatus.IN_PROGRESS, updated.getValue().getStatus());
    }

    /**
     * The rules from create also apply here: a deadline one day after the subproject's → rejected, and nothing updated.
     */
    @Test
    void update_deadlineOneDayAfterSubProject_throwsAndUpdatesNothing() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        Task form = validForm();
        form.setDeadline(SUB_DEADLINE.plusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.update(Role.MANAGER, EDIT_TASK_ID, form));
        assertEquals(TaskService.DEADLINE_OUTSIDE_SUB_PROJECT, e.getMessage());
        verify(taskRepository, never()).update(any());
    }

    /**
     * A subtask whose new deadline is one day after its task's → rejected, and nothing updated.
     */
    @Test
    void update_subtaskDeadlineOneDayAfterParent_throwsAndUpdatesNothing() {
        // Arrange
        givenSubtaskToEditExists();
        Task form = validForm();
        form.setDeadline(PARENT_DEADLINE.plusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.update(Role.MANAGER, EDIT_SUBTASK_ID, form));
        assertEquals(TaskService.DEADLINE_AFTER_PARENT_TASK, e.getMessage());
        verify(taskRepository, never()).update(any());
    }

    /**
     * A subtask with its deadline on its task's deadline → updated, and it stays under its task.
     */
    @Test
    void update_subtaskDeadlineSameDayAsParent_isAccepted() {
        // Arrange
        givenSubtaskToEditExists();
        Task form = validForm();
        form.setDeadline(PARENT_DEADLINE);

        // Act
        taskService.update(Role.MANAGER, EDIT_SUBTASK_ID, form);

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(PARENT_TASK_ID, updated.getValue().getParentTaskId());
    }

    /**
     * A task whose new deadline is one day before a subtask's → rejected with the subtask's name, and nothing updated.
     */
    @Test
    void update_taskDeadlineOneDayBeforeSubtask_throwsAndUpdatesNothing() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        givenTaskHasSubtaskWithDeadline(INSIDE);
        Task form = validForm();
        form.setDeadline(INSIDE.minusDays(1));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.update(Role.MANAGER, EDIT_TASK_ID, form));
        assertEquals(TaskService.SUBTASK_AFTER_NEW_DEADLINE.formatted(NEW_TASK_NAME), e.getMessage());
        verify(taskRepository, never()).update(any());
    }

    /**
     * A task with subtasks sends no hours (they are the subtasks' sum) → its stored hours are kept.
     */
    @Test
    void update_taskWithSubtasksAndNoHours_keepsStoredHours() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        givenTaskHasSubtaskWithDeadline(INSIDE);
        Task form = validForm();
        form.setHours(null);

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, form);

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(8, updated.getValue().getHours());
    }

    /**
     * A task with subtasks gets hours anyway (e.g. a hand-made request with 99) → its stored hours are still kept.
     */
    @Test
    void update_taskWithSubtasksAndHandMadeHours_keepsStoredHours() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        givenTaskHasSubtaskWithDeadline(INSIDE);
        Task form = validForm();
        form.setHours(99);

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, form);

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(8, updated.getValue().getHours());
    }

    /**
     * A task without subtasks and no hours → "Angiv det estimerede antal timer.", and nothing updated.
     */
    @Test
    void update_taskWithoutSubtasksAndNoHours_throwsAndUpdatesNothing() {
        // Arrange
        givenTaskToEditExists();
        Task form = validForm();
        form.setHours(null);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.update(Role.MANAGER, EDIT_TASK_ID, form));
        assertEquals(TaskService.HOURS_REQUIRED, e.getMessage());
        verify(taskRepository, never()).update(any());
    }

    // ---------- update: "Færdig" goes bottom-up (decision log) ----------

    /** Task 5 has one subtask with the given status. */
    private void givenTaskHasSubtaskWithStatus(SubProjectStatus status) {
        Task subtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, EDIT_TASK_ID, NEW_TASK_NAME, null, 4,
                INSIDE, status);
        when(taskRepository.findByParentTaskId(EDIT_TASK_ID)).thenReturn(List.of(subtask));
    }

    /**
     * A task set to "Færdig" while a subtask isn't → rejected, and nothing updated.
     */
    @Test
    void update_taskToDoneWithOpenSubtask_throwsAndUpdatesNothing() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        givenTaskHasSubtaskWithStatus(SubProjectStatus.IN_PROGRESS);
        Task form = validForm();
        form.setStatus(SubProjectStatus.DONE);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.update(Role.MANAGER, EDIT_TASK_ID, form));
        assertEquals(TaskService.SUBTASKS_NOT_DONE, e.getMessage());
        verify(taskRepository, never()).update(any());
    }

    /**
     * A task set to "Færdig" when all its subtasks are → accepted.
     */
    @Test
    void update_taskToDoneWithAllSubtasksDone_isAccepted() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        givenTaskHasSubtaskWithStatus(SubProjectStatus.DONE);
        Task form = validForm();
        form.setStatus(SubProjectStatus.DONE);

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, form);

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(SubProjectStatus.DONE, updated.getValue().getStatus());
    }

    /**
     * A finished subtask set back to "I gang" while its task is "Færdig" → rejected, and nothing updated.
     */
    @Test
    void update_subtaskReopenedUnderDoneTask_throwsAndUpdatesNothing() {
        // Arrange: subtask 6 is done, and so is its task 1
        Task doneSubtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, NEW_TASK_NAME, null, 4,
                BEFORE_PARENT_DEADLINE, SubProjectStatus.DONE);
        Task doneParent = parentTask();
        doneParent.setStatus(SubProjectStatus.DONE);
        when(taskRepository.findById(EDIT_SUBTASK_ID)).thenReturn(Optional.of(doneSubtask));
        when(taskRepository.findById(PARENT_TASK_ID)).thenReturn(Optional.of(doneParent));
        givenSubProjectExists();
        Task form = validSubtaskForm();
        form.setStatus(SubProjectStatus.IN_PROGRESS);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.update(Role.MANAGER, EDIT_SUBTASK_ID, form));
        assertEquals(TaskService.PARENT_DONE_REOPEN_SUBTASK, e.getMessage());
        verify(taskRepository, never()).update(any());
    }

    /**
     * A finished subtask set back to "I gang" while its task isn't "Færdig" → accepted.
     */
    @Test
    void update_subtaskReopenedUnderOpenTask_isAccepted() {
        // Arrange: subtask 6 is done; its task 1 is not started
        Task doneSubtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, NEW_TASK_NAME, null, 4,
                BEFORE_PARENT_DEADLINE, SubProjectStatus.DONE);
        when(taskRepository.findById(EDIT_SUBTASK_ID)).thenReturn(Optional.of(doneSubtask));
        givenParentTaskExists();
        Task form = validSubtaskForm();
        form.setStatus(SubProjectStatus.IN_PROGRESS);

        // Act
        taskService.update(Role.MANAGER, EDIT_SUBTASK_ID, form);

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(SubProjectStatus.IN_PROGRESS, updated.getValue().getStatus());
    }
    // ---------- getEffectiveHours ----------

    /**
     * A task without subtasks → its own estimated hours.
     */
    @Test
    void getEffectiveHours_noSubtasks_returnsOwnHours() {
        // Arrange
        when(taskRepository.findByParentTaskId(PARENT_TASK_ID)).thenReturn(List.of());

        // Act
        int hours = taskService.getEffectiveHours(parentTask());

        // Assert
        assertEquals(16, hours);
    }

    /**
     * A task of 16 hours with subtasks of 2 and 6 hours → 8: the sum replaces the task's own estimate.
     */
    @Test
    void getEffectiveHours_withSubtasks_returnsSumOfSubtasks() {
        // Arrange
        when(taskRepository.findByParentTaskId(PARENT_TASK_ID)).thenReturn(List.of(subtask(101, 2), subtask(102, 6)));

        // Act
        int hours = taskService.getEffectiveHours(parentTask());

        // Assert
        assertEquals(8, hours);
    }

    /**
     * A task with one subtask of 0 hours → 0, not the task's own 16: once it has subtasks, only they count.
     */
    @Test
    void getEffectiveHours_subtaskWithZeroHours_returnsZero() {
        // Arrange
        when(taskRepository.findByParentTaskId(PARENT_TASK_ID)).thenReturn(List.of(subtask(101, 0)));

        // Act
        int hours = taskService.getEffectiveHours(parentTask());

        // Assert
        assertEquals(0, hours);
    }

    // ---------- getSubtasks ----------

    /**
     * getSubtasks → the repository's subtasks of that task, so the page can show how many there are.
     */
    @Test
    void getSubtasks_returnsTheTasksSubtasks() {
        // Arrange
        List<Task> subtasks = List.of(subtask(101, 2), subtask(102, 6));
        when(taskRepository.findByParentTaskId(PARENT_TASK_ID)).thenReturn(subtasks);

        // Act
        List<Task> result = taskService.getSubtasks(parentTask());

        // Assert
        assertEquals(2, result.size());
        assertEquals(subtasks, result);
    }

    // ---------- delete ----------

    /**
     * An employee tries to delete a task → ForbiddenException, and no repository is touched.
     */
    @Test
    void delete_editorIsEmployee_throwsForbiddenAndDeletesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> taskService.delete(Role.EMPLOYEE, PARENT_TASK_ID));
        verifyNoInteractions(taskRepository, subProjectRepository, taskAssignmentRepository);
    }

    /**
     * An id no task has → NotFoundException (the 404 page), and nothing is deleted.
     */
    @Test
    void delete_unknownId_throwsNotFoundAndDeletesNothing() {
        // Arrange
        when(taskRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class, () -> taskService.delete(Role.MANAGER, 9999));
        verify(taskRepository, never()).deleteById(anyInt());
    }

    /**
     * A manager deletes an existing task → the role is checked and the task with that id is deleted.
     */
    @Test
    void delete_existingTask_deletesIt() {
        // Arrange
        when(taskRepository.findById(PARENT_TASK_ID)).thenReturn(Optional.of(parentTask()));

        // Act
        taskService.delete(Role.MANAGER, PARENT_TASK_ID);

        // Assert
        verify(userService).requireManager(Role.MANAGER);
        verify(taskRepository).deleteById(PARENT_TASK_ID);
    }

    // ---------- getTask and getProjectIdForTask ----------

    /**
     * A task id that doesn't exist → NotFoundException with "Opgaven findes ikke.".
     */
    @Test
    void getTask_unknownTask_throwsNotFound() {
        // Arrange
        when(taskRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        NotFoundException e = assertThrows(NotFoundException.class, () -> taskService.getTask(9999));
        assertEquals(TaskService.TASK_NOT_FOUND, e.getMessage());
    }

    /**
     * Task 1 → the id of the project its subproject belongs to, for the redirect to the project page.
     */
    @Test
    void getProjectIdForTask_existingTask_returnsProjectId() {
        // Arrange
        givenParentTaskExists();

        // Act
        int projectId = taskService.getProjectIdForTask(PARENT_TASK_ID);

        // Assert
        assertEquals(PROJECT_ID, projectId);
    }

    // ---------- createSubtask: valid input ----------

    /**
     * Valid input → saved under task 1, in task 1's subproject, NOT_STARTED, and the new id returned.
     * The subproject and parent in the form are ignored: they come from the parent task.
     */
    @Test
    void createSubtask_validInput_savesSubtaskUnderParentAndReturnsId() {
        // Arrange
        givenParentTaskExists();
        Task form = validSubtaskForm();
        form.setName("  Wireframes af kurven ");
        form.setSubProjectId(999);   // ignored
        form.setParentTaskId(5);     // ignored: the parent comes from the URL
        when(taskRepository.save(any(Task.class))).thenReturn(101);

        // Act
        int createdId = taskService.createSubtask(Role.MANAGER, PARENT_TASK_ID, form);

        // Assert
        assertEquals(101, createdId);
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());
        Task saved = captor.getValue();
        assertNull(saved.getId());
        assertEquals(DESIGN_SUBPROJECT_ID, saved.getSubProjectId());
        assertEquals(PARENT_TASK_ID, saved.getParentTaskId());
        assertEquals(NEW_TASK_NAME, saved.getName());
        assertEquals(12, saved.getHours());
        assertEquals(BEFORE_PARENT_DEADLINE, saved.getDeadline());
        assertEquals(SubProjectStatus.NOT_STARTED, saved.getStatus());
    }

    /**
     * A deadline on the parent's own deadline → accepted.
     */
    @Test
    void createSubtask_deadlineOnParentDeadline_isAccepted() {
        // Arrange
        givenParentTaskExists();
        Task form = validSubtaskForm();
        form.setDeadline(PARENT_DEADLINE);

        // Act
        taskService.createSubtask(Role.MANAGER, PARENT_TASK_ID, form);

        // Assert
        verify(taskRepository).save(any());
    }

    // ---------- createSubtask: access ----------

    /**
     * An employee tries to create a subtask → ForbiddenException, and nothing is looked up or saved.
     */
    @Test
    void createSubtask_creatorIsEmployee_throwsForbiddenAndSavesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> taskService.createSubtask(Role.EMPLOYEE, PARENT_TASK_ID, validSubtaskForm()));
        verifyNoInteractions(subProjectRepository, taskRepository);
    }

    // ---------- createSubtask: parent ----------

    /**
     * A parent task that doesn't exist → NotFoundException and nothing saved.
     */
    @Test
    void createSubtask_unknownParent_throwsNotFoundAndSavesNothing() {
        // Arrange
        when(taskRepository.findById(9999)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class,
                () -> taskService.createSubtask(Role.MANAGER, 9999, validSubtaskForm()));
        verify(taskRepository, never()).save(any());
    }

    /**
     * The parent is itself a subtask → rejected: only one level of subtasks, and nothing saved.
     */
    @Test
    void createSubtask_parentIsSubtask_throwsAndSavesNothing() {
        // Arrange: 101 is a subtask of task 1
        when(taskRepository.findById(101)).thenReturn(Optional.of(subtask(101, 2)));

        // Act + Assert
        NotFoundException e = assertThrows(NotFoundException.class,
                () -> taskService.createSubtask(Role.MANAGER, 101, validSubtaskForm()));
        assertEquals(TaskService.PARENT_IS_SUBTASK, e.getMessage());
        verify(taskRepository, never()).save(any());
    }

    /**
     * The parent task is "Færdig" → no new subtask under it, and nothing saved.
     */
    @Test
    void createSubtask_parentIsDone_throwsAndSavesNothing() {
        // Arrange: task 1 is done
        Task doneParent = parentTask();
        doneParent.setStatus(SubProjectStatus.DONE);
        when(taskRepository.findById(PARENT_TASK_ID)).thenReturn(Optional.of(doneParent));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.createSubtask(Role.MANAGER, PARENT_TASK_ID, validSubtaskForm()));
        assertEquals(TaskService.PARENT_DONE_NEW_SUBTASK, e.getMessage());
        verify(taskRepository, never()).save(any());
    }

    // ---------- createSubtask: invalid input ----------

    /**
     * A deadline the day after the parent's → rejected, even though it is inside the subproject's period.
     */
    @Test
    void createSubtask_deadlineAfterParent_throwsAndSavesNothing() {
        // Arrange: 11.03 is inside the subproject (01.03–20.03) but after the parent's 10.03
        givenParentTaskExists();
        Task form = validSubtaskForm();
        form.setDeadline(PARENT_DEADLINE.plusDays(1));

        // Act + Assert
        assertInvalidSubtask(form, TaskService.DEADLINE_AFTER_PARENT_TASK);
    }

    /**
     * A deadline the day before the subproject starts → rejected with the subproject message.
     */
    @Test
    void createSubtask_deadlineBeforeSubProject_throwsAndSavesNothing() {
        // Arrange
        givenParentTaskExists();
        Task form = validSubtaskForm();
        form.setDeadline(SUB_START.minusDays(1));

        // Act + Assert
        assertInvalidSubtask(form, TaskService.DEADLINE_OUTSIDE_SUB_PROJECT);
    }

    /**
     * A blank name → the same rule as for tasks: shows that the shared validation is used.
     */
    @Test
    void createSubtask_blankName_throwsAndSavesNothing() {
        // Arrange
        Task form = validSubtaskForm();
        form.setName("   ");

        // Act + Assert
        assertInvalidSubtask(form, TaskService.NAME_REQUIRED);
    }

    /**
     * Negative hours → the same rule as for tasks.
     */
    @Test
    void createSubtask_negativeHours_throwsAndSavesNothing() {
        // Arrange
        Task form = validSubtaskForm();
        form.setHours(-1);

        // Act + Assert
        assertInvalidSubtask(form, TaskService.HOURS_NEGATIVE);
    }

    /** Creating the subtask under task 1 as a manager throws InvalidInputException with the message, and nothing is saved. */
    private void assertInvalidSubtask(Task form, String expectedMessage) {
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.createSubtask(Role.MANAGER, PARENT_TASK_ID, form));
        assertEquals(expectedMessage, e.getMessage());
        verify(taskRepository, never()).save(any());
    }

    // ---------- US9: total estimated time ----------

    /** Task 2: 8 hours, no subtasks. */
    private Task userTestTask() {
        return new Task(2, DESIGN_SUBPROJECT_ID, null, USER_TEST_TASK_NAME, null,
                8, SUB_DEADLINE, SubProjectStatus.NOT_STARTED);
    }

    /** The design subproject, as the repository returns it. */
    private SubProject designSubProject() {
        return new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
    }

    /**
     * The repository returns tasks and subtasks together → getTasks keeps only the tasks.
     */
    @Test
    void getTasks_tasksAndSubtasks_returnsOnlyTasks() {
        // Arrange
        when(taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID))
                .thenReturn(List.of(parentTask(), subtask(101, 2), userTestTask()));

        // Act
        List<Task> tasks = taskService.getTasks(DESIGN_SUBPROJECT_ID);

        // Assert
        assertEquals(2, tasks.size());
        assertEquals(SKETCH_TASK_NAME, tasks.get(0).getName());
        assertEquals(USER_TEST_TASK_NAME, tasks.get(1).getName());
    }

    /**
     * A task of 16 hours with subtasks of 2 and 6, and a task of 8 hours without subtasks
     * → the tasks count as 8 and 8, and the subproject as 16.
     */
    @Test
    void getSubProjectOverviews_sumsTaskHoursPerSubProject() {
        // Arrange
        when(subProjectRepository.findSubProjectByProjectId(PROJECT_ID)).thenReturn(List.of(designSubProject()));
        when(taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID))
                .thenReturn(List.of(parentTask(), subtask(101, 2), subtask(102, 6), userTestTask()));
        when(taskRepository.findByParentTaskId(PARENT_TASK_ID)).thenReturn(List.of(subtask(101, 2), subtask(102, 6)));
        when(taskRepository.findByParentTaskId(2)).thenReturn(List.of());

        // Act
        List<SubProjectOverview> overviews = taskService.getSubProjectOverviews(PROJECT_ID);

        // Assert
        assertEquals(1, overviews.size());
        SubProjectOverview overview = overviews.get(0);
        assertEquals(16, overview.getHours());
        assertEquals(2, overview.getTasks().size());

        TaskOverview sketch = overview.getTasks().get(0);
        assertEquals(8, sketch.getHours());
        assertEquals(2, sketch.getSubtasks().size());
        assertEquals(8, overview.getTasks().get(1).getHours());
    }

    /**
     * A subproject without tasks → no tasks and 0 hours.
     */
    @Test
    void getSubProjectOverviews_subProjectWithoutTasks_hasZeroHours() {
        // Arrange
        when(subProjectRepository.findSubProjectByProjectId(PROJECT_ID)).thenReturn(List.of(designSubProject()));
        when(taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID)).thenReturn(List.of());

        // Act
        List<SubProjectOverview> overviews = taskService.getSubProjectOverviews(PROJECT_ID);

        // Assert
        assertEquals(0, overviews.get(0).getHours());
        assertTrue(overviews.get(0).getTasks().isEmpty());
    }

    /**
     * Subprojects of 10 and 8 hours → the project is 18 hours.
     */
    @Test
    void getTotalHours_sumsSubProjects() {
        // Arrange
        List<SubProjectOverview> subProjects = new ArrayList<>();
        subProjects.add(new SubProjectOverview(designSubProject(), new ArrayList<>(), 10, 10));
        subProjects.add(new SubProjectOverview(designSubProject(), new ArrayList<>(), 8, 8));

        // Act
        int total = taskService.getTotalHours(subProjects);

        // Assert
        assertEquals(18, total);
    }

    /**
     * No subprojects → 0 hours.
     */
    @Test
    void getTotalHours_noSubProjects_returnsZero() {
        // Act
        int total = taskService.getTotalHours(new ArrayList<>());

        // Assert
        assertEquals(0, total);
    }

    /**
     * One project whose only task is 8 hours → the dashboard gets 8 hours, and the hours per day
     * worked out from 8 remaining hours and the project's own dates.
     */
    @Test
    void getProjectSummaries_returnsHoursAndDailyNeedPerProject() {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, SUB_START, SUB_DEADLINE);
        when(subProjectRepository.findSubProjectByProjectId(PROJECT_ID)).thenReturn(List.of(designSubProject()));
        when(taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID)).thenReturn(List.of(userTestTask()));
        when(taskRepository.findByParentTaskId(2)).thenReturn(List.of());
        DailyNeed need = DailyNeed.perDay(2.0);
        when(dailyNeedCalculator.calculate(8, SUB_START, SUB_DEADLINE)).thenReturn(need);

        // Act
        Map<Integer, ProjectSummary> summaries = taskService.getProjectSummaries(List.of(project));

        // Assert
        assertEquals(8, summaries.get(PROJECT_ID).getHours());
        assertSame(need, summaries.get(PROJECT_ID).getDailyNeed());
        verify(subProjectRepository, times(1)).findSubProjectByProjectId(PROJECT_ID);   // overviews built once
    }

    // =====================================================================
    // US13: assign employees to tasks
    // =====================================================================

    /** Mads, the employee from h2init.sql. */
    private EmployeeSummary mads() {
        return new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
    }

    /** Task 1 exists, and Mads is the only employee that can be assigned. */
    private void givenTaskAndEmployeeExist() {
        when(taskRepository.findById(PARENT_TASK_ID)).thenReturn(Optional.of(parentTask()));
        when(userService.getAssignableEmployees()).thenReturn(List.of(mads()));
    }

    // ---------- assignEmployees: valid input ----------

    /**
     * An employee from the list → the task's assignees are replaced with that employee.
     */
    @Test
    void assignEmployees_validIds_replacesAssignees() {
        // Arrange
        givenTaskAndEmployeeExist();

        // Act
        taskService.assignEmployees(Role.MANAGER, PARENT_TASK_ID, List.of(EMPLOYEE_ID));

        // Assert
        verify(taskAssignmentRepository).replaceAssignees(PARENT_TASK_ID, List.of(EMPLOYEE_ID));
    }

    /**
     * The same id twice and an empty entry → saved once, without the empty entry.
     */
    @Test
    void assignEmployees_duplicatesAndNulls_areCleanedAway() {
        // Arrange
        givenTaskAndEmployeeExist();

        // Act
        taskService.assignEmployees(Role.MANAGER, PARENT_TASK_ID, Arrays.asList(EMPLOYEE_ID, null, EMPLOYEE_ID));

        // Assert
        verify(taskAssignmentRepository).replaceAssignees(PARENT_TASK_ID, List.of(EMPLOYEE_ID));
    }

    /**
     * No selection (null) → everyone is removed from the task.
     */
    @Test
    void assignEmployees_null_removesEveryone() {
        // Arrange
        when(taskRepository.findById(PARENT_TASK_ID)).thenReturn(Optional.of(parentTask()));

        // Act
        taskService.assignEmployees(Role.MANAGER, PARENT_TASK_ID, null);

        // Assert
        verify(taskAssignmentRepository).replaceAssignees(PARENT_TASK_ID, List.of());
    }

    // ---------- assignEmployees: access and task ----------

    /**
     * An employee tries to assign → ForbiddenException, and nothing is looked up or saved.
     */
    @Test
    void assignEmployees_employeeRole_throwsForbiddenAndSavesNothing() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> taskService.assignEmployees(Role.EMPLOYEE, PARENT_TASK_ID, List.of(EMPLOYEE_ID)));
        verifyNoInteractions(taskRepository, taskAssignmentRepository);
    }

    /**
     * A task that doesn't exist → NotFoundException, and nothing is saved.
     */
    @Test
    void assignEmployees_unknownTask_throwsNotFoundAndSavesNothing() {
        // Act + Assert
        assertThrows(NotFoundException.class,
                () -> taskService.assignEmployees(Role.MANAGER, 9999, List.of(EMPLOYEE_ID)));
        verifyNoInteractions(taskAssignmentRepository);
    }

    // ---------- assignEmployees: invalid ids ----------

    /**
     * A manager's id → rejected, because only employees can be assigned; nothing is saved.
     */
    @Test
    void assignEmployees_managerId_throwsInvalidAndSavesNothing() {
        // Arrange
        givenTaskAndEmployeeExist();

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.assignEmployees(Role.MANAGER, PARENT_TASK_ID, List.of(EMPLOYEE_ID, MANAGER_ID)));
        assertEquals(TaskService.ASSIGNEE_NOT_EMPLOYEE, e.getMessage());
        verifyNoInteractions(taskAssignmentRepository);
    }

    /**
     * An id no user has → rejected with a message instead of a database error; nothing is saved.
     */
    @Test
    void assignEmployees_unknownUserId_throwsInvalidAndSavesNothing() {
        // Arrange
        givenTaskAndEmployeeExist();

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.assignEmployees(Role.MANAGER, PARENT_TASK_ID, List.of(UNKNOWN_USER_ID)));
        assertEquals(TaskService.ASSIGNEE_NOT_EMPLOYEE, e.getMessage());
        verifyNoInteractions(taskAssignmentRepository);
    }

    // ---------- getAssigneesByTaskId and getAssignableEmployees ----------

    /**
     * A project page with a task and its subtask → both ids are looked up in one call.
     */
    @Test
    void getAssigneesByTaskId_includesSubtasks_inOneCall() {
        // Arrange: task 1 with subtask 101 in the design subproject
        TaskOverview task = new TaskOverview(parentTask(), List.of(subtask(101, 4)), 4, 4);
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
        List<SubProjectOverview> subProjects = List.of(new SubProjectOverview(subProject, List.of(task), 4, 4));
        Map<Integer, List<EmployeeSummary>> found = Map.of(101, List.of(mads()));
        when(taskAssignmentRepository.findAssignees(List.of(PARENT_TASK_ID, 101))).thenReturn(found);

        // Act
        Map<Integer, List<EmployeeSummary>> assignees = taskService.getAssigneesByTaskId(subProjects);

        // Assert
        assertSame(found, assignees);
        verify(taskAssignmentRepository, times(1)).findAssignees(any());
    }

    /**
     * An employee asks for the list of assignable employees → ForbiddenException, and the list isn't fetched.
     */
    @Test
    void getAssignableEmployees_employeeRole_throwsForbidden() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> taskService.getAssignableEmployees(Role.EMPLOYEE));
        verify(userService, never()).getAssignableEmployees();
    }

    // =====================================================================
    // US10: remaining hours (what isn't "Færdig" yet)
    // =====================================================================

    /**
     * Two open subtasks and a finished one → 2 open; the edit panel's hint and the "Færdig" rule use this count.
     */
    @Test
    void countOpenSubtasks_mixedStatuses_countsOnlyOpen() {
        // Arrange
        Task done = subtask(101, 4);
        done.setStatus(SubProjectStatus.DONE);

        // Act
        int open = taskService.countOpenSubtasks(List.of(done, subtask(102, 2), subtask(103, 3)));

        // Assert
        assertEquals(2, open);
    }

    /**
     * A task without subtasks that is "Færdig" → 0 remaining hours.
     */
    @Test
    void getRemainingHours_doneTaskWithoutSubtasks_isZero() {
        // Arrange
        Task task = parentTask();
        task.setStatus(SubProjectStatus.DONE);

        // Act
        int remaining = taskService.getRemainingHours(task, List.of());

        // Assert
        assertEquals(0, remaining);
    }

    /**
     * A task without subtasks that isn't "Færdig" → all its hours remain.
     */
    @Test
    void getRemainingHours_openTaskWithoutSubtasks_isItsHours() {
        // Act
        int remaining = taskService.getRemainingHours(parentTask(), List.of());

        // Assert
        assertEquals(16, remaining);
    }

    /**
     * A task with subtasks → only the subtasks that aren't "Færdig" count, not the task's own hours.
     */
    @Test
    void getRemainingHours_taskWithSubtasks_countsOnlyOpenSubtasks() {
        // Arrange: 4 hours done, 2 + 3 hours open
        Task done = subtask(101, 4);
        done.setStatus(SubProjectStatus.DONE);

        // Act
        int remaining = taskService.getRemainingHours(parentTask(), List.of(done, subtask(102, 2), subtask(103, 3)));

        // Assert
        assertEquals(5, remaining);
    }

    /**
     * A subproject's overview → its remaining hours are the sum of its tasks' remaining hours.
     */
    @Test
    void getSubProjectOverviews_sumsRemainingHours() {
        // Arrange: task 1 with one done and one open subtask, and a done task 2 without subtasks
        SubProject subProject = designSubProject();
        Task task2 = userTestTask();
        task2.setStatus(SubProjectStatus.DONE);
        Task doneSubtask = subtask(101, 4);
        doneSubtask.setStatus(SubProjectStatus.DONE);
        when(subProjectRepository.findSubProjectByProjectId(PROJECT_ID)).thenReturn(List.of(subProject));
        when(taskRepository.findBySubProjectId(DESIGN_SUBPROJECT_ID))
                .thenReturn(List.of(parentTask(), task2, doneSubtask, subtask(102, 2)));
        when(taskRepository.findByParentTaskId(PARENT_TASK_ID)).thenReturn(List.of(doneSubtask, subtask(102, 2)));

        // Act
        List<SubProjectOverview> overviews = taskService.getSubProjectOverviews(PROJECT_ID);

        // Assert: only subtask 102's 2 hours remain
        assertEquals(2, overviews.get(0).getRemainingHours());
    }

    // =====================================================================
    // US10: hours per day on the project page (the calculator is mocked; its own tests check the arithmetic)
    // =====================================================================

    private static final LocalDate PROJECT_START = LocalDate.of(2027, 2, 1);
    private static final LocalDate PROJECT_DEADLINE = LocalDate.of(2027, 6, 30);
    private static final LocalDate SUBTASK_DEADLINE = LocalDate.of(2027, 3, 5);

    /**
     * The project page's overviews: task 1 (6 of 10 hours left) with an open subtask 101 (6 hours)
     * and a finished subtask 102 (4 hours), in the design subproject (6 hours left).
     */
    private List<SubProjectOverview> overviewsWithTaskAndSubtasks() {
        Task open = new Task(101, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, "Åben", null, 6, SUBTASK_DEADLINE,
                SubProjectStatus.IN_PROGRESS);
        Task done = new Task(102, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, "Færdig", null, 4, SUBTASK_DEADLINE,
                SubProjectStatus.DONE);
        TaskOverview task = new TaskOverview(parentTask(), List.of(open, done), 10, 6);
        return List.of(new SubProjectOverview(designSubProject(), List.of(task), 10, 6));
    }

    /**
     * The project's number → its remaining hours (the subprojects' sum) and its own start date and deadline.
     */
    @Test
    void getProjectDailyNeed_usesRemainingHoursAndProjectDates() {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, PROJECT_START, PROJECT_DEADLINE);
        DailyNeed need = DailyNeed.perDay(1.0);
        when(dailyNeedCalculator.calculate(6, PROJECT_START, PROJECT_DEADLINE)).thenReturn(need);

        // Act
        DailyNeed result = taskService.getProjectDailyNeed(project, overviewsWithTaskAndSubtasks());

        // Assert
        assertSame(need, result);
    }

    /**
     * Each subproject's number → its remaining hours and its own start date and deadline, by subproject id.
     */
    @Test
    void getSubProjectDailyNeeds_usesEachSubProjectsHoursAndDates() {
        // Arrange
        DailyNeed need = DailyNeed.perDay(1.0);
        when(dailyNeedCalculator.calculate(6, SUB_START, SUB_DEADLINE)).thenReturn(need);

        // Act
        Map<Integer, DailyNeed> needs = taskService.getSubProjectDailyNeeds(overviewsWithTaskAndSubtasks());

        // Assert
        assertSame(need, needs.get(DESIGN_SUBPROJECT_ID));
    }

    /**
     * Tasks and subtasks get their own number with the subproject's start date and their own deadline;
     * an open subtask counts its hours, a finished one 0.
     */
    @Test
    void getTaskDailyNeeds_tasksAndSubtasks_useSubProjectStartAndOwnDeadline() {
        // Arrange
        when(dailyNeedCalculator.calculate(anyInt(), any(), any())).thenReturn(DailyNeed.perDay(1.0));

        // Act
        Map<Integer, DailyNeed> needs = taskService.getTaskDailyNeeds(overviewsWithTaskAndSubtasks());

        // Assert
        verify(dailyNeedCalculator).calculate(6, SUB_START, PARENT_DEADLINE);    // task 1: its subtasks' open hours
        verify(dailyNeedCalculator).calculate(6, SUB_START, SUBTASK_DEADLINE);   // subtask 101, open
        verify(dailyNeedCalculator).calculate(0, SUB_START, SUBTASK_DEADLINE);   // subtask 102, Færdig
        assertEquals(3, needs.size());
    }

    // =====================================================================
    // US15: the competence a task requires
    // =====================================================================

    private static final Competence UX_DESIGN = new Competence(2, "UX-design");
    private static final Competence FRONTEND = new Competence(3, "Frontend");

    /** Mads with the given competences. */
    private EmployeeSummary madsWith(Competence... competences) {
        EmployeeSummary mads = mads();
        mads.setCompetences(List.of(competences));
        return mads;
    }

    /** Task 1 requiring the given competence (null for none). */
    private Task parentTaskRequiring(Integer competenceId) {
        Task task = parentTask();
        task.setCompetenceId(competenceId);
        return task;
    }

    // ---------- create, createSubtask and update ----------

    /** A competence from the list → checked against the list and saved with the task. */
    @Test
    void create_competenceInList_savesIt() {
        // Arrange
        givenSubProjectExists();
        Task form = validForm();
        form.setCompetenceId(FRONTEND.getId());

        // Act
        taskService.create(Role.MANAGER, DESIGN_SUBPROJECT_ID, form);

        // Assert
        verify(userService).requireCompetenceInList(FRONTEND.getId());
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());
        assertEquals(FRONTEND.getId(), captor.getValue().getCompetenceId());
    }

    /** A competence that isn't in the list → the list's message, and nothing is saved. */
    @Test
    void create_competenceNotInList_throwsAndSavesNothing() {
        // Arrange
        Task form = validForm();
        form.setCompetenceId(999);
        doThrow(new InvalidInputException(UserService.COMPETENCE_NOT_IN_LIST))
                .when(userService).requireCompetenceInList(999);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> taskService.create(Role.MANAGER, DESIGN_SUBPROJECT_ID, form));
        assertEquals(UserService.COMPETENCE_NOT_IN_LIST, e.getMessage());
        verify(taskRepository, never()).save(any());
    }

    /** A subtask with a competence → saved with it, like a task. */
    @Test
    void createSubtask_withCompetence_savesIt() {
        // Arrange
        givenParentTaskExists();
        Task form = validSubtaskForm();
        form.setCompetenceId(UX_DESIGN.getId());

        // Act
        taskService.createSubtask(Role.MANAGER, PARENT_TASK_ID, form);

        // Assert
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());
        assertEquals(UX_DESIGN.getId(), captor.getValue().getCompetenceId());
    }

    /** Editing a task and choosing a competence → it is saved with the other values. */
    @Test
    void update_competenceInForm_isSaved() {
        // Arrange
        givenTaskToEditExists();
        givenSubProjectExists();
        Task form = validForm();
        form.setCompetenceId(FRONTEND.getId());

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, form);

        // Assert
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(captor.capture());
        assertEquals(FRONTEND.getId(), captor.getValue().getCompetenceId());
    }

    /** Editing a task that requires UX-design and choosing none → it no longer requires one. */
    @Test
    void update_noCompetenceInForm_clearsIt() {
        // Arrange: task 5 requires UX-design
        Task existing = new Task(EDIT_TASK_ID, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 8, INSIDE,
                SubProjectStatus.IN_PROGRESS);
        existing.setCompetenceId(UX_DESIGN.getId());
        when(taskRepository.findById(EDIT_TASK_ID)).thenReturn(Optional.of(existing));
        givenSubProjectExists();

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, validForm());

        // Assert
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(captor.capture());
        assertNull(captor.getValue().getCompetenceId());
    }

    // ---------- lacksCompetence ----------

    /** The task requires UX-design and Mads only has Frontend → he lacks it. */
    @Test
    void lacksCompetence_employeeWithoutIt_returnsTrue() {
        // Arrange
        Task task = parentTaskRequiring(UX_DESIGN.getId());

        // Act
        boolean lacks = taskService.lacksCompetence(task, madsWith(FRONTEND));

        // Assert
        assertTrue(lacks);
    }

    /** The task requires Frontend and Mads has it → no warning. */
    @Test
    void lacksCompetence_employeeWithIt_returnsFalse() {
        // Arrange
        Task task = parentTaskRequiring(FRONTEND.getId());

        // Act
        boolean lacks = taskService.lacksCompetence(task, madsWith(UX_DESIGN, FRONTEND));

        // Assert
        assertFalse(lacks);
    }

    /** The task requires nothing → nobody lacks anything, not even an employee without competences. */
    @Test
    void lacksCompetence_taskRequiresNone_returnsFalse() {
        // Arrange
        Task task = parentTaskRequiring(null);

        // Act
        boolean lacks = taskService.lacksCompetence(task, madsWith());

        // Assert
        assertFalse(lacks);
    }

    // ---------- the pages' warnings ----------

    /**
     * Task 1 requires UX-design and Mads lacks it; its subtask requires nothing → only task 1 is in the map, with Mads.
     */
    @Test
    void findLackingCompetenceByTaskId_onlyTasksWhereSomeoneLacksIt() {
        // Arrange
        Task subtask = subtask(101, 4);
        TaskOverview task = new TaskOverview(parentTaskRequiring(UX_DESIGN.getId()), List.of(subtask), 4, 4);
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
        List<SubProjectOverview> subProjects = List.of(new SubProjectOverview(subProject, List.of(task), 4, 4));
        Map<Integer, List<EmployeeSummary>> assignees = Map.of(
                PARENT_TASK_ID, List.of(madsWith(FRONTEND)),
                101, List.of(madsWith(FRONTEND)));

        // Act
        Map<Integer, Set<Integer>> lacking = taskService.findLackingCompetenceByTaskId(subProjects, assignees);

        // Assert
        assertEquals(Map.of(PARENT_TASK_ID, Set.of(EMPLOYEE_ID)), lacking);
    }

    /** The project page's assignees → their competences are added in one call for all tasks. */
    @Test
    void getAssigneesByTaskId_addsCompetencesOnce() {
        // Arrange
        TaskOverview task = new TaskOverview(parentTask(), List.of(subtask(101, 4)), 4, 4);
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
        List<SubProjectOverview> subProjects = List.of(new SubProjectOverview(subProject, List.of(task), 4, 4));
        EmployeeSummary mads = mads();
        when(taskAssignmentRepository.findAssignees(List.of(PARENT_TASK_ID, 101)))
                .thenReturn(Map.of(PARENT_TASK_ID, List.of(mads)));

        // Act
        taskService.getAssigneesByTaskId(subProjects);

        // Assert
        verify(userService, times(1)).addCompetences(List.of(mads));
    }

    /** The Tildel page's employees → returned with their competences added. */
    @Test
    void getAssignableEmployees_manager_addsCompetences() {
        // Arrange
        List<EmployeeSummary> employees = List.of(mads());
        when(userService.getAssignableEmployees()).thenReturn(employees);

        // Act
        List<EmployeeSummary> result = taskService.getAssignableEmployees(Role.MANAGER);

        // Assert
        assertSame(employees, result);
        verify(userService).addCompetences(employees);
    }
}