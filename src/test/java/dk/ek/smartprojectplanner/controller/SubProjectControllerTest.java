package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.SubProjectService;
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
 * Web tests for SubProjectController: requests through MockMvc, the services are mocked.
 * RoleCheck is real: a manager passes, and an employee gets the 403 page.
 */
@WebMvcTest(SubProjectController.class)
class SubProjectControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SubProjectService subProjectService;

    @MockitoBean
    private ProjectService projectService;

    private Project project;

    @BeforeEach
    void setUp() {
        project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        when(projectService.getProject(PROJECT_ID)).thenReturn(project);
    }

    // ---------- the form (GET) ----------

    /**
     * A manager opens the form → it shows, with the project, an empty subproject set to "Ikke startet",
     * and the three status choices.
     */
    @Test
    void showCreateForm_manager_showsFormWithProjectAndDefaultStatus() throws Exception {
        // Arrange: the project exists (setUp)

        // Act + Assert
        mockMvc.perform(get(SubProjectController.NEW_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(view().name(SubProjectController.FORM_VIEW))
                .andExpect(model().attribute(SubProjectController.PROJECT, project))
                .andExpect(model().attribute(SubProjectController.SUB_PROJECT,
                        hasProperty("status", is(WorkStatus.NOT_STARTED))))
                .andExpect(model().attribute(SubProjectController.STATUSES, WorkStatus.values()))
                // the rendered form must post to the controller's path (the US5 lesson)
                .andExpect(content().string(containsString("action=\"/projects/" + PROJECT_ID + "/subprojects\"")));
    }

    /**
     * An employee opens the form → the 403 page, and the project is never looked up.
     */
    @Test
    void showCreateForm_employee_shows403Page() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(get(SubProjectController.NEW_PATH, PROJECT_ID).sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(projectService, never()).getProject(anyInt());
    }

    /**
     * An unknown project id → the 404 page.
     */
    @Test
    void showCreateForm_unknownProject_shows404Page() throws Exception {
        // Arrange
        when(projectService.getProject(999)).thenThrow(new NotFoundException("Projektet findes ikke."));

        // Act + Assert
        mockMvc.perform(get(SubProjectController.NEW_PATH, 999).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    // ---------- submitting the form (POST) ----------

    /**
     * Valid input → the service gets the fields with the project id from the URL, then redirect
     * to the project page with "Delprojektet er oprettet."
     */
    @Test
    void create_validInput_savesAndRedirectsToProjectPageWithFlash() throws Exception {
        // Arrange: create does nothing (the mock's default), so the input counts as valid

        // Act
        mockMvc.perform(post(SubProjectController.CREATE_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_SUBPROJECT_NAME)
                        .param("startDate", "2027-05-01")
                        .param("deadline", "2027-05-28")
                        .param("status", "IN_PROGRESS"))
                // Assert
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID))
                .andExpect(flash().attribute(SubProjectController.FLASH, SubProjectController.CREATED));

        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectService).create(eq(Role.MANAGER), saved.capture());
        assertEquals(PROJECT_ID, saved.getValue().getProjectId());
        assertEquals(NEW_SUBPROJECT_NAME, saved.getValue().getName());
        assertEquals(LocalDate.of(2027, 5, 1), saved.getValue().getStartDate());
        assertEquals(DEADLINE, saved.getValue().getDeadline());
        assertEquals(WorkStatus.IN_PROGRESS, saved.getValue().getStatus());
    }

    /**
     * A projectId sent in the form is ignored: the project in the URL decides where the subproject goes.
     */
    @Test
    void create_projectIdInForm_isOverriddenByUrl() throws Exception {
        // Arrange: someone adds projectId=99 to the request by hand

        // Act
        mockMvc.perform(post(SubProjectController.CREATE_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("projectId", "99")
                        .param("name", NEW_SUBPROJECT_NAME)
                        .param("startDate", "2027-05-01")
                        .param("deadline", "2027-05-28")
                        .param("status", "NOT_STARTED"))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID));

        // Assert
        ArgumentCaptor<SubProject> saved = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectService).create(eq(Role.MANAGER), saved.capture());
        assertEquals(PROJECT_ID, saved.getValue().getProjectId());
    }

    /**
     * The service rejects the input (e.g. outside the project's period) → the form again,
     * with the service's message, the typed values and the project.
     */
    @Test
    void create_ruleBroken_showsFormAgainWithMessageAndTypedValues() throws Exception {
        // Arrange
        when(subProjectService.create(any(), any()))
                .thenThrow(new InvalidInputException("Delprojektet kan ikke starte før projektet."));

        // Act + Assert
        mockMvc.perform(post(SubProjectController.CREATE_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", "For tidligt")
                        .param("startDate", "2027-02-01")
                        .param("deadline", "2027-03-15")
                        .param("status", "NOT_STARTED"))
                .andExpect(status().isOk())
                .andExpect(view().name(SubProjectController.FORM_VIEW))
                .andExpect(model().attribute(SubProjectController.ERROR, "Delprojektet kan ikke starte før projektet."))
                .andExpect(model().attribute(SubProjectController.SUB_PROJECT, hasProperty("name", is("For tidligt"))))
                .andExpect(model().attribute(SubProjectController.PROJECT, project));
    }

    /**
     * A date that can't be read → the form again with the date message, and nothing is created.
     */
    @Test
    void create_malformedDate_showsFormAndCreatesNothing() throws Exception {
        // Arrange: nothing to stub; the service must not be asked to create

        // Act + Assert
        mockMvc.perform(post(SubProjectController.CREATE_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", "Projekt")
                        .param("startDate", "ikke-en-dato")
                        .param("deadline", "2027-05-28")
                        .param("status", "NOT_STARTED"))
                .andExpect(view().name(SubProjectController.FORM_VIEW))
                .andExpect(model().attributeHasFieldErrors(SubProjectController.SUB_PROJECT, "startDate"))
                .andExpect(model().attribute(SubProjectController.ERROR, SubProjectController.INVALID_INPUT));
        verify(subProjectService, never()).create(any(), any());
    }

    /**
     * An employee submits the form anyway (e.g. by hand) → the 403 page, and nothing is created.
     */
    @Test
    void create_employee_shows403PageAndCreatesNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(post(SubProjectController.CREATE_PATH, PROJECT_ID).sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", NEW_SUBPROJECT_NAME)
                        .param("startDate", "2027-05-01")
                        .param("deadline", "2027-05-28")
                        .param("status", "NOT_STARTED"))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(subProjectService, never()).create(any(), any());
    }

    /**
     * An unknown project id → the 404 page, and nothing is created.
     */
    @Test
    void create_unknownProject_shows404PageAndCreatesNothing() throws Exception {
        // Arrange
        when(projectService.getProject(999)).thenThrow(new NotFoundException("Projektet findes ikke."));

        // Act + Assert
        mockMvc.perform(post(SubProjectController.CREATE_PATH, 999).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_SUBPROJECT_NAME)
                        .param("startDate", "2027-05-01")
                        .param("deadline", "2027-05-28")
                        .param("status", "NOT_STARTED"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(subProjectService, never()).create(any(), any());
    }

    // ---------- US7: update (POST) ----------

    private static final String UPDATE_URL = "/subprojects/" + DESIGN_SUBPROJECT_ID + "/update";

    /** The design subproject exists in the webshop project. */
    private void givenSubProjectExists() {
        when(subProjectService.getSubProject(DESIGN_SUBPROJECT_ID)).thenReturn(new SubProject(DESIGN_SUBPROJECT_ID,
                PROJECT_ID, DESIGN_SUBPROJECT_NAME, WorkStatus.NOT_STARTED, START, DEADLINE));
    }

    /**
     * Valid panel → the service gets the id from the URL and the values, then back to the project page with a flash.
     */
    @Test
    void update_validInput_callsServiceAndRedirectsToProjectWithFlash() throws Exception {
        // Arrange
        givenSubProjectExists();

        // Act
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", "Nyt navn")
                        .param("status", "DONE")
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.toString()))
                // Assert
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID))
                .andExpect(flash().attribute(SubProjectController.FLASH, SubProjectController.UPDATED));

        ArgumentCaptor<SubProject> form = ArgumentCaptor.forClass(SubProject.class);
        verify(subProjectService).update(eq(Role.MANAGER), eq(DESIGN_SUBPROJECT_ID), form.capture());
        assertEquals("Nyt navn", form.getValue().getName());
        assertEquals(WorkStatus.DONE, form.getValue().getStatus());
    }

    /**
     * A rule is broken → back to the project page with the subproject's panel open and the message as an error.
     */
    @Test
    void update_ruleBroken_reopensPanelWithMessage() throws Exception {
        // Arrange
        givenSubProjectExists();
        doThrow(new InvalidInputException("Delprojektet kan ikke slutte efter projektets deadline."))
                .when(subProjectService).update(eq(Role.MANAGER), eq(DESIGN_SUBPROJECT_ID), any());

        // Act + Assert
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", DESIGN_SUBPROJECT_NAME)
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.plusDays(1).toString()))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID + "?editSubProject=" + DESIGN_SUBPROJECT_ID))
                .andExpect(flash().attribute(SubProjectController.ERROR, "Delprojektet kan ikke slutte efter projektets deadline."));
    }

    /**
     * A date the form can't read → back to the project page with the subproject's panel open and
     * the date message, and the service is never called.
     */
    @Test
    void update_malformedDate_reopensPanelAndNeverUpdates() throws Exception {
        // Arrange
        givenSubProjectExists();

        // Act + Assert
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", DESIGN_SUBPROJECT_NAME)
                        .param("startDate", "ikke-en-dato")
                        .param("deadline", DEADLINE.toString()))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID + "?editSubProject=" + DESIGN_SUBPROJECT_ID))
                .andExpect(flash().attribute(SubProjectController.ERROR, SubProjectController.INVALID_INPUT));
        verify(subProjectService, never()).update(any(), anyInt(), any());
    }

    /**
     * An employee posts the panel anyway → the 403 page, and nothing is updated.
     */
    @Test
    void update_employee_shows403PageAndUpdatesNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(post(UPDATE_URL).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", DESIGN_SUBPROJECT_NAME)
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(subProjectService, never()).update(any(), anyInt(), any());
    }

    /**
     * An id no subproject has → the 404 page, and nothing is updated.
     */
    @Test
    void update_unknownId_shows404Page() throws Exception {
        // Arrange
        when(subProjectService.getSubProject(9999)).thenThrow(new NotFoundException("Delprojektet findes ikke."));

        // Act + Assert
        mockMvc.perform(post("/subprojects/9999/update").sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", DESIGN_SUBPROJECT_NAME)
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.toString()))
                .andExpect(status().isNotFound());
        verify(subProjectService, never()).update(any(), anyInt(), any());
    }

    // ---------- US8: delete (POST) ----------

    private static final String DELETE_URL = "/subprojects/" + DESIGN_SUBPROJECT_ID + "/delete";

    /**
     * A manager confirms the dialog → the service deletes the subproject, then back to its project page with a flash.
     */
    @Test
    void delete_manager_callsServiceAndRedirectsToProjectWithFlash() throws Exception {
        // Arrange
        givenSubProjectExists();

        // Act
        mockMvc.perform(post(DELETE_URL).sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID))
                .andExpect(flash().attribute(SubProjectController.FLASH, SubProjectController.DELETED));
        verify(subProjectService).delete(Role.MANAGER, DESIGN_SUBPROJECT_ID);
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
        verify(subProjectService, never()).delete(any(), anyInt());
    }

    /**
     * An id no subproject has → the 404 page, and nothing is deleted.
     */
    @Test
    void delete_unknownId_shows404PageAndDeletesNothing() throws Exception {
        // Arrange
        when(subProjectService.getSubProject(9999)).thenThrow(new NotFoundException("Delprojektet findes ikke."));

        // Act + Assert
        mockMvc.perform(post("/subprojects/9999/delete").sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(subProjectService, never()).delete(any(), anyInt());
    }

    // ---------- F2: another manager's project ----------

    /** Another manager creates a subproject in the project → the 404 page, and nothing is created. */
    @Test
    void create_otherManager_shows404PageAndCreatesNothing() throws Exception {
        // Arrange: the project isn't this manager's
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(SubProjectController.CREATE_PATH, PROJECT_ID)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_SUBPROJECT_NAME))
                .andExpect(status().isNotFound());
        verify(subProjectService, never()).create(any(), any());
    }

    /** Another manager changes a subproject in the project → the 404 page, and nothing is updated. */
    @Test
    void update_otherManager_shows404PageAndUpdatesNothing() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService)
                .requireAccessToSubProject(OTHER_MANAGER_ID, Role.MANAGER, DESIGN_SUBPROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(SubProjectController.UPDATE_PATH, DESIGN_SUBPROJECT_ID)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_SUBPROJECT_NAME))
                .andExpect(status().isNotFound());
        verify(subProjectService, never()).update(any(), anyInt(), any());
    }

    /** Another manager deletes a subproject in the project → the 404 page, and nothing is deleted. */
    @Test
    void delete_otherManager_shows404PageAndDeletesNothing() throws Exception {
        // Arrange: the subproject's project isn't this manager's
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService)
                .requireAccessToSubProject(OTHER_MANAGER_ID, Role.MANAGER, DESIGN_SUBPROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(DELETE_URL).sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound());
        verify(subProjectService, never()).delete(any(), anyInt());
    }

    /** Another manager opens the new-subproject form for the project → the 404 page, and the project isn't read. */
    @Test
    void showCreateForm_otherManager_shows404Page() throws Exception {
        // Arrange: the project isn't this manager's
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService)
                .requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(get(SubProjectController.NEW_PATH, PROJECT_ID)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(projectService, never()).getProject(anyInt());
    }
}
