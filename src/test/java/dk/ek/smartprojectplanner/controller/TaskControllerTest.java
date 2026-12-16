package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.TaskService;
import dk.ek.smartprojectplanner.service.UserService;
import dk.ek.smartprojectplanner.model.Competence;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Web tests for TaskController: requests through MockMvc, TaskService is mocked.
 * Tests that return a view render tasks/form.html.
 */
@WebMvcTest(TaskController.class)
class TaskControllerTest {

    private static final String NEW_URL = "/subprojects/" + DESIGN_SUBPROJECT_ID + "/tasks/new";
    private static final String CREATE_URL = "/subprojects/" + DESIGN_SUBPROJECT_ID + "/tasks";
    private static final LocalDate TASK_DEADLINE = LocalDate.of(2027, 3, 10);

    /** Task 1, "Skitser af checkout-flow", is the parent in the subtask tests. */
    private static final int PARENT_TASK_ID = 1;
    private static final String NEW_SUBTASK_URL = "/tasks/" + PARENT_TASK_ID + "/subtasks/new";
    private static final String CREATE_SUBTASK_URL = "/tasks/" + PARENT_TASK_ID + "/subtasks";
    private static final String PROJECT_URL = "/projects/" + PROJECT_ID;
    private static final LocalDate SUBTASK_DEADLINE = LocalDate.of(2027, 3, 5);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TaskService taskService;

    @MockitoBean
    private UserService userService;   // US15: the competence list; returns an empty list unless a test stubs it

    @MockitoBean
    private ProjectService projectService;   // F2: the access check; does nothing unless told to throw

    /** The design subproject exists, so the form can show its name and period. */
    @BeforeEach
    void givenSubProjectExists() {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 20));
        lenient().when(taskService.getSubProject(DESIGN_SUBPROJECT_ID)).thenReturn(subProject);
    }

    /** Task 1 exists in the webshop project, so the subtask form can show its name and link back. */
    @BeforeEach
    void givenParentTaskExists() {
        Task parent = new Task(PARENT_TASK_ID, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null,
                16, TASK_DEADLINE, WorkStatus.NOT_STARTED);
        lenient().when(taskService.getTask(PARENT_TASK_ID)).thenReturn(parent);
        lenient().when(taskService.getProjectIdForTask(PARENT_TASK_ID)).thenReturn(PROJECT_ID);
    }

    /**
     * A manager opens the form → an empty task, the subproject's name, and a form that posts to the create path.
     */
    @Test
    void showCreateForm_manager_showsEmptyFormForSubProject() throws Exception {
        // Act + Assert
        mockMvc.perform(get(NEW_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.FORM_VIEW))
                .andExpect(model().attributeExists(TaskController.TASK))
                .andExpect(content().string(containsString(DESIGN_SUBPROJECT_NAME)))
                .andExpect(content().string(containsString("action=\"" + CREATE_URL + "\"")));
    }

    /**
     * An employee opens the form → the 403 page.
     */
    @Test
    void showCreateForm_employee_shows403Page() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(get(NEW_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * A subproject that doesn't exist → the 404 page.
     */
    @Test
    void showCreateForm_unknownSubProject_shows404Page() throws Exception {
        // Arrange
        when(taskService.getSubProject(9999)).thenThrow(new NotFoundException("Delprojektet findes ikke."));

        // Act + Assert
        mockMvc.perform(get("/subprojects/9999/tasks/new")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * Valid form → the service gets the role, the subproject from the URL and the form values,
     * then redirect to an empty form with the flash message.
     */
    @Test
    void create_validInput_callsServiceAndRedirectsWithFlash() throws Exception {
        // Act
        mockMvc.perform(post(CREATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "12")
                        .param("deadline", TASK_DEADLINE.toString()))
                // Assert
                .andExpect(redirectedUrl(PROJECT_URL))
                .andExpect(flash().attribute(TaskController.FLASH, TaskController.CREATED));

        ArgumentCaptor<Task> form = ArgumentCaptor.forClass(Task.class);
        verify(taskService).create(eq(Role.MANAGER), eq(DESIGN_SUBPROJECT_ID), form.capture());
        assertEquals(NEW_TASK_NAME, form.getValue().getName());
        assertEquals(12, form.getValue().getHours());
        assertEquals(TASK_DEADLINE, form.getValue().getDeadline());
    }

    /**
     * Service rejects the input → form shown again with the service's message and the typed values.
     */
    @Test
    void create_ruleBroken_showsFormAgainWithMessageAndTypedValues() throws Exception {
        // Arrange
        when(taskService.create(eq(Role.MANAGER), eq(DESIGN_SUBPROJECT_ID), any()))
                .thenThrow(new InvalidInputException("Timerne kan ikke være negative."));

        // Act + Assert
        mockMvc.perform(post(CREATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "-3")
                        .param("deadline", TASK_DEADLINE.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.FORM_VIEW))
                .andExpect(model().attribute(TaskController.ERROR, "Timerne kan ikke være negative."))
                .andExpect(model().attribute(TaskController.TASK, hasProperty("hours", is(-3))));
    }

    /**
     * Hours that aren't a number → form shown again with the "couldn't read" message; the service never creates.
     */
    @Test
    void create_unreadableHours_showsFormAgainAndCreatesNothing() throws Exception {
        // Act + Assert
        mockMvc.perform(post(CREATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "tolv")
                        .param("deadline", TASK_DEADLINE.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.FORM_VIEW))
                .andExpect(model().attribute(TaskController.ERROR, TaskController.UNREADABLE_INPUT));
        verify(taskService, never()).create(any(), anyInt(), any());
    }

    /**
     * An employee submits the form anyway (e.g. by hand) → the 403 page, and nothing is created.
     */
    @Test
    void create_employee_shows403PageAndCreatesNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(post(CREATE_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "12")
                        .param("deadline", TASK_DEADLINE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(taskService, never()).create(any(), anyInt(), any());
    }

    // =====================================================================
    // US6: create a subtask
    // =====================================================================

    /**
     * A manager opens the subtask form → an empty task, the parent's name, a form that posts to the
     * subtask path, and a back link to the project page.
     */
    @Test
    void showCreateSubtaskForm_manager_showsEmptyFormForParentTask() throws Exception {
        // Act + Assert
        mockMvc.perform(get(NEW_SUBTASK_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.SUBTASK_FORM_VIEW))
                .andExpect(model().attributeExists(TaskController.TASK))
                .andExpect(content().string(containsString(SKETCH_TASK_NAME)))
                .andExpect(content().string(containsString("action=\"" + CREATE_SUBTASK_URL + "\"")))
                .andExpect(content().string(containsString("href=\"" + PROJECT_URL + "\"")));
    }

    /**
     * An employee opens the subtask form → the 403 page.
     */
    @Test
    void showCreateSubtaskForm_employee_shows403Page() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(get(NEW_SUBTASK_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * A parent task that doesn't exist → the 404 page.
     */
    @Test
    void showCreateSubtaskForm_unknownTask_shows404Page() throws Exception {
        // Arrange
        when(taskService.getTask(9999)).thenThrow(new NotFoundException("Opgaven findes ikke."));

        // Act + Assert
        mockMvc.perform(get("/tasks/9999/subtasks/new")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * A parent that is itself a subtask → the 404 page, so no form is shown.
     */
    @Test
    void showCreateSubtaskForm_parentIsSubtask_shows404Page() throws Exception {
        // Arrange: 101 is a subtask of task 1
        Task subtask = new Task(101, DESIGN_SUBPROJECT_ID, PARENT_TASK_ID, "Wireframes", null,
                4, SUBTASK_DEADLINE, WorkStatus.NOT_STARTED);
        when(taskService.getTask(101)).thenReturn(subtask);
        doThrow(new NotFoundException("En delopgave kan ikke have sine egne delopgaver."))
                .when(taskService).requireCanHaveSubtasks(subtask);

        // Act
        mockMvc.perform(get("/tasks/101/subtasks/new")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * Valid form → the service gets the role, the parent from the URL and the form values,
     * then redirect to the project page with the flash message.
     */
    @Test
    void createSubtask_validInput_callsServiceAndRedirectsToProjectWithFlash() throws Exception {
        // Act
        mockMvc.perform(post(CREATE_SUBTASK_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "4")
                        .param("deadline", SUBTASK_DEADLINE.toString()))
                // Assert
                .andExpect(redirectedUrl(PROJECT_URL))
                .andExpect(flash().attribute(TaskController.FLASH, TaskController.SUBTASK_CREATED));

        ArgumentCaptor<Task> form = ArgumentCaptor.forClass(Task.class);
        verify(taskService).createSubtask(eq(Role.MANAGER), eq(PARENT_TASK_ID), form.capture());
        assertEquals(NEW_TASK_NAME, form.getValue().getName());
        assertEquals(4, form.getValue().getHours());
        assertEquals(SUBTASK_DEADLINE, form.getValue().getDeadline());
    }

    /**
     * Service rejects the input → subtask form shown again with the service's message and the typed values.
     */
    @Test
    void createSubtask_ruleBroken_showsFormAgainWithMessageAndTypedValues() throws Exception {
        // Arrange
        when(taskService.createSubtask(eq(Role.MANAGER), eq(PARENT_TASK_ID), any()))
                .thenThrow(new InvalidInputException("Deadline må ikke ligge efter opgavens deadline."));

        // Act + Assert
        mockMvc.perform(post(CREATE_SUBTASK_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "4")
                        .param("deadline", "2027-03-15"))
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.SUBTASK_FORM_VIEW))
                .andExpect(model().attribute(TaskController.ERROR, "Deadline må ikke ligge efter opgavens deadline."))
                .andExpect(model().attribute(TaskController.TASK, hasProperty("hours", is(4))));
    }

    /**
     * Hours that aren't a number → subtask form shown again with the "couldn't read" message; nothing created.
     */
    @Test
    void createSubtask_unreadableHours_showsFormAgainAndCreatesNothing() throws Exception {
        // Act + Assert
        mockMvc.perform(post(CREATE_SUBTASK_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "fire")
                        .param("deadline", SUBTASK_DEADLINE.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.SUBTASK_FORM_VIEW))
                .andExpect(model().attribute(TaskController.ERROR, TaskController.UNREADABLE_INPUT));
        verify(taskService, never()).createSubtask(any(), anyInt(), any());
    }

    /**
     * An employee submits the subtask form anyway → the 403 page, and nothing is created.
     */
    @Test
    void createSubtask_employee_shows403PageAndCreatesNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(post(CREATE_SUBTASK_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "4")
                        .param("deadline", SUBTASK_DEADLINE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(taskService, never()).createSubtask(any(), anyInt(), any());
    }

    /**
     * A parent task that doesn't exist → the 404 page, not the form again.
     */
    @Test
    void createSubtask_unknownTask_shows404Page() throws Exception {
        // Arrange
        when(taskService.createSubtask(eq(Role.MANAGER), eq(9999), any()))
                .thenThrow(new NotFoundException("Opgaven findes ikke."));

        // Act
        mockMvc.perform(post("/tasks/9999/subtasks").sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "4")
                        .param("deadline", SUBTASK_DEADLINE.toString()))
                // Assert
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    // =====================================================================
    // US13: assign employees to a task or subtask
    // =====================================================================

    private static final String ASSIGN_URL = "/tasks/" + PARENT_TASK_ID + "/assignees";

    /** Mads, the employee from TestData. */
    private User mads() {
        return new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
    }

    /**
     * A manager opens the form → every employee as a checkbox, with the ones already assigned ticked.
     */
    @Test
    void showAssignForm_manager_showsEmployeesWithAssignedTicked() throws Exception {
        // Arrange
        when(taskService.getAssignableEmployees(Role.MANAGER)).thenReturn(List.of(mads()));
        when(taskService.getAssignees(PARENT_TASK_ID)).thenReturn(List.of(mads()));

        // Act
        mockMvc.perform(get(ASSIGN_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.ASSIGN_VIEW))
                .andExpect(model().attribute(TaskController.ASSIGNED_IDS, List.of(EMPLOYEE_ID)))
                .andExpect(content().string(containsString(EMPLOYEE_NAME)))
                .andExpect(content().string(containsString("checked")));
    }

    /**
     * An employee opens the form → the 403 page.
     */
    @Test
    void showAssignForm_employee_shows403Page() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act
        mockMvc.perform(get(ASSIGN_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * A task that doesn't exist → the 404 page.
     */
    @Test
    void showAssignForm_unknownTask_shows404Page() throws Exception {
        // Arrange
        when(taskService.getTask(9999)).thenThrow(new NotFoundException("Opgaven findes ikke."));

        // Act
        mockMvc.perform(get("/tasks/9999/assignees")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * Ticked employees → the service gets the role, the task from the URL and the ids,
     * then redirect to the project page with the flash message.
     */
    @Test
    void assign_validIds_callsServiceAndRedirectsToProjectWithFlash() throws Exception {
        // Act
        mockMvc.perform(post(ASSIGN_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("userIds", String.valueOf(EMPLOYEE_ID)))
                // Assert
                .andExpect(redirectedUrl(PROJECT_URL))
                .andExpect(flash().attribute(TaskController.FLASH, TaskController.ASSIGNED));
        verify(taskService).assignEmployees(Role.MANAGER, PARENT_TASK_ID, List.of(EMPLOYEE_ID));
    }

    /**
     * No box ticked → the browser sends no ids, so the service gets null and removes everyone.
     */
    @Test
    void assign_nothingTicked_callsServiceWithNull() throws Exception {
        // Act
        mockMvc.perform(post(ASSIGN_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(redirectedUrl(PROJECT_URL));
        verify(taskService).assignEmployees(eq(Role.MANAGER), eq(PARENT_TASK_ID), isNull());
    }

    /**
     * The service rejects an id → the form is shown again with the message and the boxes the user ticked.
     */
    @Test
    void assign_invalidId_showsFormAgainWithMessageAndTicks() throws Exception {
        // Arrange
        doThrow(new InvalidInputException("Vælg kun medarbejdere fra listen."))
                .when(taskService).assignEmployees(eq(Role.MANAGER), eq(PARENT_TASK_ID), any());

        // Act
        mockMvc.perform(post(ASSIGN_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("userIds", String.valueOf(EMPLOYEE_ID), String.valueOf(UNKNOWN_USER_ID)))
                // Assert
                .andExpect(status().isOk())
                .andExpect(view().name(TaskController.ASSIGN_VIEW))
                .andExpect(model().attribute(TaskController.ERROR, "Vælg kun medarbejdere fra listen."))
                .andExpect(model().attribute(TaskController.ASSIGNED_IDS, List.of(EMPLOYEE_ID, UNKNOWN_USER_ID)));
    }

    /**
     * An employee submits the form anyway → the 403 page, and nobody is assigned.
     */
    @Test
    void assign_employee_shows403PageAndAssignsNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act
        mockMvc.perform(post(ASSIGN_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE)
                        .param("userIds", String.valueOf(EMPLOYEE_ID)))
                // Assert
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(taskService, never()).assignEmployees(any(), anyInt(), any());
    }

    // ---------- US7: update (POST) ----------

    private static final String UPDATE_URL = "/tasks/" + PARENT_TASK_ID + "/update";

    /**
     * Valid panel → the service gets the id from the URL and the values, then back to the project page with a flash.
     */
    @Test
    void update_validInput_callsServiceAndRedirectsToProjectWithFlash() throws Exception {
        // Act
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", "Nyt navn")
                        .param("hours", "20")
                        .param("deadline", TASK_DEADLINE.toString())
                        .param("status", "IN_PROGRESS"))
                // Assert
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID))
                .andExpect(flash().attribute(TaskController.FLASH, TaskController.UPDATED));

        ArgumentCaptor<Task> form = ArgumentCaptor.forClass(Task.class);
        verify(taskService).update(eq(Role.MANAGER), eq(PARENT_TASK_ID), form.capture());
        assertEquals("Nyt navn", form.getValue().getName());
        assertEquals(20, form.getValue().getHours());
        assertEquals(WorkStatus.IN_PROGRESS, form.getValue().getStatus());
    }

    /**
     * A task with subtasks sends no hours → the service gets null hours and decides (it keeps the stored ones).
     */
    @Test
    void update_noHours_passesNullHoursToService() throws Exception {
        // Act
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", SKETCH_TASK_NAME)
                        .param("deadline", TASK_DEADLINE.toString()))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID));

        // Assert
        ArgumentCaptor<Task> form = ArgumentCaptor.forClass(Task.class);
        verify(taskService).update(eq(Role.MANAGER), eq(PARENT_TASK_ID), form.capture());
        assertEquals(null, form.getValue().getHours());
    }

    /**
     * A rule is broken → back to the project page with the task's panel open and the message as an error.
     */
    @Test
    void update_ruleBroken_reopensPanelWithMessage() throws Exception {
        // Arrange
        doThrow(new InvalidInputException("Deadline skal ligge inden for delprojektets periode."))
                .when(taskService).update(eq(Role.MANAGER), eq(PARENT_TASK_ID), any());

        // Act + Assert
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", SKETCH_TASK_NAME)
                        .param("hours", "16")
                        .param("deadline", "2028-01-01"))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID + "?editTask=" + PARENT_TASK_ID))
                .andExpect(flash().attribute(TaskController.ERROR, "Deadline skal ligge inden for delprojektets periode."));
    }

    /**
     * Hours that aren't a number → the panel opens again with the "couldn't read" message, and nothing is updated.
     */
    @Test
    void update_hoursNotANumber_reopensPanelAndNeverUpdates() throws Exception {
        // Act + Assert
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", SKETCH_TASK_NAME)
                        .param("hours", "mange")
                        .param("deadline", TASK_DEADLINE.toString()))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID + "?editTask=" + PARENT_TASK_ID))
                .andExpect(flash().attribute(TaskController.ERROR, TaskController.UNREADABLE_INPUT));
        verify(taskService, never()).update(any(), anyInt(), any());
    }

    /**
     * An employee posts the panel anyway → the 403 page, and nothing is updated.
     */
    @Test
    void update_employee_shows403PageAndUpdatesNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", SKETCH_TASK_NAME)
                        .param("hours", "16")
                        .param("deadline", TASK_DEADLINE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(taskService, never()).update(any(), anyInt(), any());
    }

    // ---------- US8: delete (POST) ----------

    private static final String DELETE_URL = "/tasks/" + PARENT_TASK_ID + "/delete";

    /**
     * A manager confirms the dialog → the service deletes the task, then back to its project page with a flash.
     */
    @Test
    void delete_manager_callsServiceAndRedirectsToProjectWithFlash() throws Exception {
        // Act: the task's project id comes from setUp
        mockMvc.perform(post(DELETE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(redirectedUrl(PROJECT_URL))
                .andExpect(flash().attribute(TaskController.FLASH, TaskController.DELETED));
        verify(taskService).delete(Role.MANAGER, PARENT_TASK_ID);
    }

    /**
     * An employee posts to the delete path → the 403 page, and nothing is deleted.
     */
    @Test
    void delete_employee_shows403PageAndDeletesNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(post(DELETE_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(taskService, never()).delete(any(), anyInt());
    }

    /**
     * An id no task has → the 404 page, and nothing is deleted.
     */
    @Test
    void delete_unknownId_shows404PageAndDeletesNothing() throws Exception {
        // Arrange
        when(taskService.getProjectIdForTask(9999)).thenThrow(new NotFoundException("Opgaven findes ikke."));

        // Act + Assert
        mockMvc.perform(post("/tasks/9999/delete").sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(taskService, never()).delete(any(), anyInt());
    }

    // =====================================================================
    // US15: the competence a task requires
    // =====================================================================

    private static final Competence UX_DESIGN = new Competence(2, "UX-design");
    private static final Competence FRONTEND = new Competence(3, "Frontend");

    /** The list holds UX-design and Frontend. */
    private void givenCompetenceList() {
        when(userService.getCompetenceList(Role.MANAGER)).thenReturn(List.of(UX_DESIGN, FRONTEND));
    }

    /** A manager opens the task form → a competence select with "Ingen" first and the list after. */
    @Test
    void showCreateForm_manager_showsCompetenceSelect() throws Exception {
        // Arrange
        givenCompetenceList();

        // Act
        mockMvc.perform(get(NEW_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"competenceId\"")))
                .andExpect(content().string(containsString("<option value=\"\" selected=\"selected\">Ingen</option>")))
                .andExpect(content().string(containsString("<option value=\"2\">UX-design</option>")));
    }

    /** A manager opens the subtask form → the same competence select. */
    @Test
    void showCreateSubtaskForm_manager_showsCompetenceSelect() throws Exception {
        // Arrange
        givenCompetenceList();

        // Act
        mockMvc.perform(get(NEW_SUBTASK_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"competenceId\"")))
                .andExpect(content().string(containsString("<option value=\"3\">Frontend</option>")));
    }

    /** A chosen competence → passed on to the service with the other values. */
    @Test
    void create_withCompetence_passesItToService() throws Exception {
        // Act
        mockMvc.perform(post(CREATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "12")
                        .param("deadline", TASK_DEADLINE.toString())
                        .param("competenceId", "3"))
                .andExpect(redirectedUrl(PROJECT_URL));

        // Assert
        ArgumentCaptor<Task> form = ArgumentCaptor.forClass(Task.class);
        verify(taskService).create(eq(Role.MANAGER), eq(DESIGN_SUBPROJECT_ID), form.capture());
        assertEquals(FRONTEND.getId(), form.getValue().getCompetenceId());
    }

    /** "Ingen" sends an empty value → the service gets null, so the task requires none. */
    @Test
    void create_noCompetence_passesNullToService() throws Exception {
        // Act
        mockMvc.perform(post(CREATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "12")
                        .param("deadline", TASK_DEADLINE.toString())
                        .param("competenceId", ""))
                .andExpect(redirectedUrl(PROJECT_URL));

        // Assert
        ArgumentCaptor<Task> form = ArgumentCaptor.forClass(Task.class);
        verify(taskService).create(eq(Role.MANAGER), eq(DESIGN_SUBPROJECT_ID), form.capture());
        assertNull(form.getValue().getCompetenceId());
    }

    /** The edit panel's competence → passed on to the update. */
    @Test
    void update_withCompetence_passesItToService() throws Exception {
        // Act
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", SKETCH_TASK_NAME)
                        .param("hours", "16")
                        .param("deadline", TASK_DEADLINE.toString())
                        .param("competenceId", "2"))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID));

        // Assert
        ArgumentCaptor<Task> form = ArgumentCaptor.forClass(Task.class);
        verify(taskService).update(eq(Role.MANAGER), eq(PARENT_TASK_ID), form.capture());
        assertEquals(UX_DESIGN.getId(), form.getValue().getCompetenceId());
    }

    /**
     * The Tildel page for a task that requires UX-design → the requirement at the top, each employee's competences,
     * and a warning next to Mads, who lacks it. His box can still be ticked.
     */
    @Test
    void showAssignForm_taskWithCompetence_showsRequirementAndWhoLacksIt() throws Exception {
        // Arrange
        Task task = new Task(PARENT_TASK_ID, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null,
                16, TASK_DEADLINE, WorkStatus.NOT_STARTED);
        task.setCompetenceId(UX_DESIGN.getId());
        User mads = mads();
        mads.setCompetences(List.of(FRONTEND));
        when(taskService.getTask(PARENT_TASK_ID)).thenReturn(task);
        when(taskService.getAssignableEmployees(Role.MANAGER)).thenReturn(List.of(mads));
        when(taskService.findLackingCompetence(task, List.of(mads))).thenReturn(Set.of(EMPLOYEE_ID));
        givenCompetenceList();

        // Act
        mockMvc.perform(get(ASSIGN_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(TaskController.LACKING_IDS, Set.of(EMPLOYEE_ID)))
                .andExpect(content().string(containsString("Opgaven kræver:")))
                .andExpect(content().string(containsString("<span class=\"competence\">Frontend</span>")))
                .andExpect(content().string(containsString("<span class=\"warning-text\">Mangler UX-design</span>")))
                .andExpect(content().string(containsString("name=\"userIds\" value=\"" + EMPLOYEE_ID + "\"")));
    }

    // ---------- F2: another manager's project ----------

    /** Another manager creates a task in the subproject → the 404 page, and nothing is created. */
    @Test
    void create_otherManager_shows404PageAndCreatesNothing() throws Exception {
        // Arrange: the subproject's project isn't this manager's
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService)
                .requireAccessToSubProject(OTHER_MANAGER_ID, Role.MANAGER, DESIGN_SUBPROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(CREATE_URL)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", "Ny opgave"))
                .andExpect(status().isNotFound());
        verify(taskService, never()).create(any(), anyInt(), any());
    }

    /** Another manager changes a task → the 404 page, and nothing is updated. */
    @Test
    void update_otherManager_shows404PageAndUpdatesNothing() throws Exception {
        // Arrange: the task belongs to a project that isn't this manager's
        when(taskService.getProjectIdForTask(PARENT_TASK_ID)).thenReturn(PROJECT_ID);
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(TaskController.UPDATE_PATH, PARENT_TASK_ID)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", "Nyt navn"))
                .andExpect(status().isNotFound());
        verify(taskService, never()).update(any(), anyInt(), any());
    }

    /** Another manager assigns employees to a task → the 404 page, and nothing is assigned. */
    @Test
    void assign_otherManager_shows404PageAndAssignsNothing() throws Exception {
        // Arrange
        when(taskService.getProjectIdForTask(PARENT_TASK_ID)).thenReturn(PROJECT_ID);
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(ASSIGN_URL)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("userIds", String.valueOf(EMPLOYEE_ID)))
                .andExpect(status().isNotFound());
        verify(taskService, never()).assignEmployees(any(), anyInt(), any());
    }

    /** Another manager deletes a task → the 404 page, and nothing is deleted. */
    @Test
    void delete_otherManager_shows404PageAndDeletesNothing() throws Exception {
        // Arrange: the task belongs to a project that isn't this manager's
        when(taskService.getProjectIdForTask(PARENT_TASK_ID)).thenReturn(PROJECT_ID);
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(DELETE_URL).sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound());
        verify(taskService, never()).delete(any(), anyInt());
    }

    /** Another manager opens the new-task form in the subproject → the 404 page, and the subproject isn't read. */
    @Test
    void showCreateForm_otherManager_shows404Page() throws Exception {
        // Arrange: the subproject's project isn't this manager's
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService)
                .requireAccessToSubProject(OTHER_MANAGER_ID, Role.MANAGER, DESIGN_SUBPROJECT_ID);

        // Act + Assert
        mockMvc.perform(get(NEW_URL).sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(taskService, never()).getSubProject(anyInt());
    }

    /** Another manager opens the new-subtask form under a task → the 404 page, and the task isn't read. */
    @Test
    void showCreateSubtaskForm_otherManager_shows404Page() throws Exception {
        // Arrange: the task belongs to a project that isn't this manager's
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(get(NEW_SUBTASK_URL).sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(taskService, never()).getTask(anyInt());
    }

    /** Another manager creates a subtask under a task → the 404 page, and nothing is created. */
    @Test
    void createSubtask_otherManager_shows404PageAndCreatesNothing() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(CREATE_SUBTASK_URL)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "4")
                        .param("deadline", SUBTASK_DEADLINE.toString()))
                .andExpect(status().isNotFound());
        verify(taskService, never()).createSubtask(any(), anyInt(), any());
    }

    /** Another manager opens the assign form for a task → the 404 page, and the assignees aren't read. */
    @Test
    void showAssignForm_otherManager_shows404Page() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(get(ASSIGN_URL).sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(taskService, never()).getAssignees(anyInt());
    }
}
