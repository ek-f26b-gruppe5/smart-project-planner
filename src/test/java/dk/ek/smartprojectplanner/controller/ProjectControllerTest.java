package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.SubProjectService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;

import java.util.List;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Web tests for ProjectController: requests through MockMvc, ProjectService is mocked.
 * Tests that return a view render projects/list.html or projects/form.html.
 */
@WebMvcTest(ProjectController.class)
class ProjectControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProjectService projectService;

    @MockitoBean
    private SubProjectService subProjectService;

    // ---------- Redirects ----------

    /**
     * Not logged in → redirected to /login, and the service is never called.
     */
    @Test
    void list_notLoggedIn_redirectsToLogin() throws Exception {
        // Arrange: no userId in the session

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH))
                .andExpect(redirectedUrl("/login"));
        verifyNoInteractions(projectService);
    }

    /**
     * Valid form → the service gets the session's userId and the form values, then redirect to the list with the flash message.
     */
    @Test
    void create_validInput_callsServiceAndRedirectsToListWithFlash() throws Exception {
        // Arrange: nothing to stub; create returns 0, which the controller doesn't use

        // Act
        mockMvc.perform(post(ProjectController.CREATE_PATH).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", PROJECT_NAME)
                        .param("description", PROJECT_DESCRIPTION)
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.toString()))
                // Assert
                .andExpect(redirectedUrl(ProjectController.LIST_PATH))
                .andExpect(flash().attribute(ProjectController.FLASH, ProjectController.CREATED));

        ArgumentCaptor<Project> form = ArgumentCaptor.forClass(Project.class);
        verify(projectService).create(eq(Role.MANAGER), eq(MANAGER_ID), form.capture());
        assertEquals(PROJECT_NAME, form.getValue().getName());
        assertEquals(PROJECT_DESCRIPTION, form.getValue().getDescription());
        assertEquals(START, form.getValue().getStartDate());
        assertEquals(DEADLINE, form.getValue().getDeadline());
    }

    // ---------- Render a view (need the templates) ----------

    /**
     * Logged in → the list view gets the user's projects from the service.
     */
    @Test
    void list_loggedIn_putsUsersProjectsInModel() throws Exception {
        // Arrange
        List<Project> projects = List.of(new Project(5, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE));
        when(projectService.getProjects(MANAGER_ID)).thenReturn(projects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ProjectController.LIST_VIEW))
                .andExpect(model().attribute(ProjectController.PROJECTS, projects));
    }

    @Test
    void detail_validId_showsDetailViewWithProjectAndSubProjects() throws Exception {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        List<SubProject> subProjects = List.of(
                new SubProject(1, PROJECT_ID, DESIGN_SUBPROJECT_NAME, SubProjectStatus.IN_PROGRESS, START, DEADLINE)
        );
        when(projectService.getProject(PROJECT_ID)).thenReturn(project);
        when(subProjectService.getSubProjects(PROJECT_ID)).thenReturn(subProjects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ProjectController.DETAIL_VIEW))
                .andExpect(model().attribute(ProjectController.PROJECT, project))
                .andExpect(model().attribute(ProjectController.SUB_PROJECTS, subProjects));
    }
    

    /**
     * The empty form page gets an empty project to bind to.
     */
    @Test
    void showCreateForm_putsEmptyProjectInModel() throws Exception {
        // Arrange: logged in, nothing else

        // Act + Assert
        mockMvc.perform(get(ProjectController.NEW_PATH).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(view().name(ProjectController.FORM_VIEW))
                .andExpect(model().attributeExists(ProjectController.PROJECT))
                // the rendered form must post to the controller's path (the US5 lesson)
                .andExpect(content().string(containsString("action=\"" + ProjectController.CREATE_PATH + "\"")));
    }

    /**
     * Service rejects the input → form shown again with the service's message and the typed values.
     */
    @Test
    void create_ruleBroken_showsFormAgainWithMessageAndTypedValues() throws Exception {
        // Arrange
        when(projectService.create(eq(Role.MANAGER), eq(MANAGER_ID), any()))
                .thenThrow(new InvalidInputException("Deadline kan ikke ligge før startdatoen."));

        // Act + Assert
        mockMvc.perform(post(ProjectController.CREATE_PATH).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", "Baglæns")
                        .param("startDate", DEADLINE.toString())
                        .param("deadline", START.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name(ProjectController.FORM_VIEW))
                .andExpect(model().attribute(ProjectController.ERROR, "Deadline kan ikke ligge før startdatoen."))
                .andExpect(model().attribute(ProjectController.PROJECT, hasProperty("name", is("Baglæns"))));
    }

    /**
     * A date that can't be read → form shown again with the date message, and nothing is created.
     */
    @Test
    void create_malformedDate_showsFormAndNeverCallsService() throws Exception {
        // Arrange: nothing to stub; the service must not be reached

        // Act + Assert
        mockMvc.perform(post(ProjectController.CREATE_PATH).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", PROJECT_NAME)
                        .param("startDate", "ikke-en-dato")
                        .param("deadline", DEADLINE.toString()))
                .andExpect(view().name(ProjectController.FORM_VIEW))
                .andExpect(model().attributeHasFieldErrors(ProjectController.PROJECT, "startDate"))
                .andExpect(model().attribute(ProjectController.ERROR, ProjectController.INVALID_DATE));
        verify(projectService, never()).create(any(), anyInt(), any());
    }

    // ---------- App shell on the list page (where users land after login) ----------

    /**
     * A manager sees "Medarbejdere" in the sidebar, linking to the employee form.
     */
    @Test
    void list_manager_sidebarShowsEmployeesLink() throws Exception {
        // Arrange: getProjects returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("href=\"" + UserController.NEW_EMPLOYEE_PATH + "\"")));
    }

    /**
     * An employee doesn't see the "Medarbejdere" link.
     */
    @Test
    void list_employee_sidebarHidesEmployeesLink() throws Exception {
        // Arrange: getProjects returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(content().string(not(containsString("href=\"" + UserController.NEW_EMPLOYEE_PATH + "\""))));
    }

    // ---------- only managers create projects ----------

    /**
     * An employee opens the create form → the 403 page.
     */
    @Test
    void showCreateForm_employee_shows403Page() throws Exception {
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(projectService).requireCanCreate(Role.EMPLOYEE);

        // Act + Assert
        mockMvc.perform(get(ProjectController.NEW_PATH).sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * An employee submits the form anyway (e.g. by hand) → the 403 page, and nothing is created.
     */
    @Test
    void create_employee_shows403PageAndCreatesNothing() throws Exception {
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(projectService).requireCanCreate(Role.EMPLOYEE);

        // Act + Assert
        mockMvc.perform(post(ProjectController.CREATE_PATH).sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", PROJECT_NAME)
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(projectService, never()).create(any(), anyInt(), any());
    }

    /**
     * A manager sees "+ Opret projekt" on the list.
     */
    @Test
    void list_manager_showsCreateButton() throws Exception {
        // Arrange: getProjects returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("href=\"" + ProjectController.NEW_PATH + "\"")));
    }

    /**
     * An employee doesn't see "+ Opret projekt".
     */
    @Test
    void list_employee_hidesCreateButton() throws Exception {
        // Arrange: getProjects returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(content().string(not(containsString("href=\"" + ProjectController.NEW_PATH + "\""))));
    }

    // ---------- Project page (detail) ----------

    /**
     * An existing project → its page, with the project and its subprojects in the model.
     */
    @Test
    void detail_existingProject_showsProjectAndSubProjects() throws Exception {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        List<SubProject> subProjects = List.of(new SubProject(10, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                SubProjectStatus.IN_PROGRESS, START, START.plusDays(14)));
        when(projectService.getProject(PROJECT_ID)).thenReturn(project);
        when(subProjectService.getSubProjects(PROJECT_ID)).thenReturn(subProjects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ProjectController.DETAIL_VIEW))
                .andExpect(model().attribute(ProjectController.PROJECT, project))
                .andExpect(model().attribute(ProjectController.SUB_PROJECTS, subProjects))
                .andExpect(content().string(containsString(DESIGN_SUBPROJECT_NAME)));
    }

    /**
     * A project without subprojects → its page says "Ingen delprojekter endnu."
     */
    @Test
    void detail_noSubProjects_showsEmptyText() throws Exception {
        // Arrange: getSubProjects returns an empty list (the mock's default)
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE));

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ingen delprojekter endnu.")));
    }

    /**
     * An unknown project id → the 404 page, and its subprojects are never looked up.
     */
    @Test
    void detail_unknownProject_shows404Page() throws Exception {
        // Arrange
        when(projectService.getProject(999)).thenThrow(new NotFoundException("Projektet findes ikke."));

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, 999).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verifyNoInteractions(subProjectService);
    }

    /**
     * Not logged in → redirected to /login, and nothing is looked up.
     */
    @Test
    void detail_notLoggedIn_redirectsToLogin() throws Exception {
        // Arrange: no session

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID))
                .andExpect(redirectedUrl("/login"));
        verifyNoInteractions(projectService, subProjectService);
    }

    /**
     * A manager sees "+ Opret delprojekt", linking to the subproject form.
     */
    @Test
    void detail_manager_showsCreateSubProjectButton() throws Exception {
        // Arrange
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE));

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("href=\"/projects/" + PROJECT_ID + "/subprojects/new\"")));
    }

    /**
     * An employee doesn't see "+ Opret delprojekt".
     */
    @Test
    void detail_employee_hidesCreateSubProjectButton() throws Exception {
        // Arrange
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE));

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(content().string(not(containsString("/subprojects/new"))));
    }
}