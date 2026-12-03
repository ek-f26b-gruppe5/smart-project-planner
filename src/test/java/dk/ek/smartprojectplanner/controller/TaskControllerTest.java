package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.service.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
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

    private static final String NEW_URL = "/sub-projects/" + DESIGN_SUBPROJECT_ID + "/tasks/new";
    private static final String CREATE_URL = "/sub-projects/" + DESIGN_SUBPROJECT_ID + "/tasks";
    private static final LocalDate TASK_DEADLINE = LocalDate.of(2027, 3, 10);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TaskService taskService;

    /** The design subproject exists, so the form can show its name and period. */
    @BeforeEach
    void givenSubProjectExists() {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.NOT_STARTED, 0, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 20));
        lenient().when(taskService.getSubProject(DESIGN_SUBPROJECT_ID)).thenReturn(subProject);
    }

    /**
     * Not logged in → redirected to /login, and the service is never called.
     */
    @Test
    void showCreateForm_notLoggedIn_redirectsToLogin() throws Exception {
        // Act + Assert
        mockMvc.perform(get(NEW_URL))
                .andExpect(redirectedUrl("/login"));
        verifyNoInteractions(taskService);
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
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(taskService).requireCanCreate(Role.EMPLOYEE);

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
        mockMvc.perform(get("/sub-projects/9999/tasks/new")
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
                .andExpect(redirectedUrl(NEW_URL))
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
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(taskService).requireCanCreate(Role.EMPLOYEE);

        // Act + Assert
        mockMvc.perform(post(CREATE_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", NEW_TASK_NAME)
                        .param("hours", "12")
                        .param("deadline", TASK_DEADLINE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(taskService, never()).create(any(), anyInt(), any());
    }
}
