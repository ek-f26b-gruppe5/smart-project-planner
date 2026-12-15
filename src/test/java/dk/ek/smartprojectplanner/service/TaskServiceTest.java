package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.view.SubProjectOverview;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.view.TaskOverview;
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

    @InjectMocks
    private TaskService taskService;

    /** The design subproject (01.03–20.03) exists, so valid input can be saved. */
    private void givenSubProjectExists() {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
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
        assertEquals(WorkStatus.NOT_STARTED, saved.getStatus());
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
        // Arrange: the real RoleCheck refuses this role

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
        form.setName("a".repeat(InputRules.MAX_NAME_LENGTH + 1));

        // Act + Assert
        assertInvalid(form, InputRules.NAME_TOO_LONG);
    }

    /**
     * A description of 1001 characters → "Beskrivelsen må højst være 1000 tegn." and nothing saved.
     */
    @Test
    void create_descriptionTooLong_throwsAndSavesNothing() {
        // Arrange
        Task form = validForm();
        form.setDescription("a".repeat(InputRules.MAX_DESCRIPTION_LENGTH + 1));

        // Act + Assert
        assertInvalid(form, InputRules.DESCRIPTION_TOO_LONG);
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
        assertInvalid(form, InputRules.DEADLINE_REQUIRED);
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
                16, PARENT_DEADLINE, WorkStatus.NOT_STARTED);
    }

    /** A subtask of task 1 with the given id and hours. */
    private Task subtask(int id, int hours) {
        return new Task(id, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, "Delopgave " + id, null,
                hours, BEFORE_PARENT_DEADLINE, WorkStatus.NOT_STARTED);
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
                WorkStatus.IN_PROGRESS);
        when(taskRepository.findById(EDIT_TASK_ID)).thenReturn(Optional.of(task));
    }

    /** Subtask 6 of task 1 exists, and so does task 1 (deadline 10.03) and the design subproject. */
    private void givenSubtaskToEditExists() {
        Task subtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, NEW_TASK_NAME, null, 4,
                BEFORE_PARENT_DEADLINE, WorkStatus.NOT_STARTED);
        when(taskRepository.findById(EDIT_SUBTASK_ID)).thenReturn(Optional.of(subtask));
        givenParentTaskExists();
    }

    /** Task 5 has one subtask with the given deadline. */
    private void givenTaskHasSubtaskWithDeadline(LocalDate deadline) {
        Task subtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, EDIT_TASK_ID, NEW_TASK_NAME, null, 4,
                deadline, WorkStatus.NOT_STARTED);
        when(taskRepository.findByParentTaskId(EDIT_TASK_ID)).thenReturn(List.of(subtask));
    }

    /**
     * An employee tries to update a task → ForbiddenException, and the repository is never touched.
     */
    @Test
    void update_editorIsEmployee_throwsForbiddenAndUpdatesNothing() {
        // Arrange: the real RoleCheck refuses this role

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
        form.setStatus(WorkStatus.DONE);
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
        assertEquals(WorkStatus.DONE, updated.getStatus());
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
        assertEquals(WorkStatus.IN_PROGRESS, updated.getValue().getStatus());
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
    private void givenTaskHasSubtaskWithStatus(WorkStatus status) {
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
        givenTaskHasSubtaskWithStatus(WorkStatus.IN_PROGRESS);
        Task form = validForm();
        form.setStatus(WorkStatus.DONE);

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
        givenTaskHasSubtaskWithStatus(WorkStatus.DONE);
        Task form = validForm();
        form.setStatus(WorkStatus.DONE);

        // Act
        taskService.update(Role.MANAGER, EDIT_TASK_ID, form);

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(WorkStatus.DONE, updated.getValue().getStatus());
    }

    /**
     * A finished subtask set back to "I gang" while its task is "Færdig" → rejected, and nothing updated.
     */
    @Test
    void update_subtaskReopenedUnderDoneTask_throwsAndUpdatesNothing() {
        // Arrange: subtask 6 is done, and so is its task 1
        Task doneSubtask = new Task(EDIT_SUBTASK_ID, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, NEW_TASK_NAME, null, 4,
                BEFORE_PARENT_DEADLINE, WorkStatus.DONE);
        Task doneParent = parentTask();
        doneParent.setStatus(WorkStatus.DONE);
        when(taskRepository.findById(EDIT_SUBTASK_ID)).thenReturn(Optional.of(doneSubtask));
        when(taskRepository.findById(PARENT_TASK_ID)).thenReturn(Optional.of(doneParent));
        givenSubProjectExists();
        Task form = validSubtaskForm();
        form.setStatus(WorkStatus.IN_PROGRESS);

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
                BEFORE_PARENT_DEADLINE, WorkStatus.DONE);
        when(taskRepository.findById(EDIT_SUBTASK_ID)).thenReturn(Optional.of(doneSubtask));
        givenParentTaskExists();
        Task form = validSubtaskForm();
        form.setStatus(WorkStatus.IN_PROGRESS);

        // Act
        taskService.update(Role.MANAGER, EDIT_SUBTASK_ID, form);

        // Assert
        ArgumentCaptor<Task> updated = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).update(updated.capture());
        assertEquals(WorkStatus.IN_PROGRESS, updated.getValue().getStatus());
    }
    // ---------- delete ----------

    /**
     * An employee tries to delete a task → ForbiddenException, and no repository is touched.
     */
    @Test
    void delete_editorIsEmployee_throwsForbiddenAndDeletesNothing() {
        // Arrange: the real RoleCheck refuses this role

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
        assertEquals(WorkStatus.NOT_STARTED, saved.getStatus());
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
        // Arrange: the real RoleCheck refuses this role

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
        doneParent.setStatus(WorkStatus.DONE);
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

    /** A subtask as it sits in a project page's tree: its own hours, nothing below it. */
    private TaskOverview leaf(Task subtask) {
        return new TaskOverview(subtask, List.of(), subtask.getHours(), subtask.getHours(), null);
    }

    /** The design subproject, as the repository returns it. */
    private SubProject designSubProject() {
        return new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
    }

    // =====================================================================
    // US13: assign employees to tasks
    // =====================================================================

    /** Mads, the employee from h2init.sql. */
    private User mads() {
        return new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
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
        // Arrange: the real RoleCheck refuses this role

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
        TaskOverview task = new TaskOverview(parentTask(), List.of(leaf(subtask(101, 4))), 4, 4, null);
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
        List<SubProjectOverview> subProjects = List.of(new SubProjectOverview(subProject, List.of(task), 4, 4, null));
        Map<Integer, List<User>> found = Map.of(101, List.of(mads()));
        when(taskAssignmentRepository.findAssignees(List.of(PARENT_TASK_ID, 101))).thenReturn(found);

        // Act
        Map<Integer, List<User>> assignees = taskService.getAssigneesByTaskId(subProjects);

        // Assert
        assertSame(found, assignees);
        verify(taskAssignmentRepository, times(1)).findAssignees(any());
    }

    /**
     * An employee asks for the list of assignable employees → ForbiddenException, and the list isn't fetched.
     */
    @Test
    void getAssignableEmployees_employeeRole_throwsForbidden() {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> taskService.getAssignableEmployees(Role.EMPLOYEE));
        verify(userService, never()).getAssignableEmployees();
    }

    // =====================================================================
    // US15: the competence a task requires
    // =====================================================================

    private static final Competence UX_DESIGN = new Competence(2, "UX-design");
    private static final Competence FRONTEND = new Competence(3, "Frontend");

    /** Mads with the given competences. */
    private User madsWith(Competence... competences) {
        User mads = mads();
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
                WorkStatus.IN_PROGRESS);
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
        TaskOverview task = new TaskOverview(parentTaskRequiring(UX_DESIGN.getId()), List.of(leaf(subtask)), 4, 4, null);
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
        List<SubProjectOverview> subProjects = List.of(new SubProjectOverview(subProject, List.of(task), 4, 4, null));
        Map<Integer, List<User>> assignees = Map.of(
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
        TaskOverview task = new TaskOverview(parentTask(), List.of(leaf(subtask(101, 4))), 4, 4, null);
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, SUB_START, SUB_DEADLINE);
        List<SubProjectOverview> subProjects = List.of(new SubProjectOverview(subProject, List.of(task), 4, 4, null));
        User mads = mads();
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
        List<User> employees = List.of(mads());
        when(userService.getAssignableEmployees()).thenReturn(employees);

        // Act
        List<User> result = taskService.getAssignableEmployees(Role.MANAGER);

        // Assert
        assertSame(employees, result);
        verify(userService).addCompetences(employees);
    }
}