package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.model.view.DailyNeed;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.view.ProjectOverview;
import dk.ek.smartprojectplanner.model.view.SubProjectOverview;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.view.TaskOverview;
import dk.ek.smartprojectplanner.service.ProjectOverviewService;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private ProjectOverviewService projectOverviewService;

    @MockitoBean
    private TaskService taskService;

    @MockitoBean
    private UserService userService;   // US15: the competence list; returns an empty list unless a test stubs it

    /** By default a project page has no subprojects; tests that need a tree give one with givenOverview. */
    @BeforeEach
    void givenEmptyOverview() {
        givenOverview(List.of());
    }

    /**
     * The project page's tree: the project from projectService.getProject with the given subprojects.
     * The project's hours are the subprojects' sum; its hours per day are left out ("–").
     */
    private void givenOverview(List<SubProjectOverview> subProjects) {
        givenOverview(subProjects, null);
    }

    /** The same, with the project's own hours per day. */
    private void givenOverview(List<SubProjectOverview> subProjects, DailyNeed projectNeed) {
        int hours = 0;
        for (SubProjectOverview subProject : subProjects) {
            hours += subProject.getHours();
        }
        int total = hours;
        when(projectOverviewService.getProjectOverview(any())).thenAnswer(invocation ->
                new ProjectOverview(invocation.getArgument(0), subProjects, total, total, projectNeed));
    }

    /** A subtask, or a task without subtasks, as it sits in the tree: its own hours, nothing below it. */
    private static TaskOverview leaf(Task task) {
        return new TaskOverview(task, List.of(), task.getHours(), task.getHours(), null);
    }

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
        when(projectService.getProjectsFor(eq(MANAGER_ID), any())).thenReturn(projects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ProjectController.LIST_VIEW))
                .andExpect(model().attribute(ProjectController.PROJECTS, projects));
    }

    /**
     * An employee → "Mine projekter": the projects they have tasks in, not the (empty) list of projects they manage.
     */
    @Test
    void list_employee_showsAssignedProjects() throws Exception {
        // Arrange
        List<Project> projects = List.of(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE));
        when(projectService.getProjectsFor(EMPLOYEE_ID, Role.EMPLOYEE)).thenReturn(projects);

        // Act
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(ProjectController.PROJECTS, projects));
    }

    /**
     * US9: the project page shows the hours per task, per subproject and for the whole project.
     * A task with subtasks says its hours are their sum, and the subtasks are listed under it.
     */
    @Test
    void detail_withTasks_showsHoursPerTaskSubProjectAndProject() throws Exception {
        // Arrange: one subproject of 10 hours, with a task of 4 hours made of two subtasks (1 + 3)
        // and a task of 6 hours without subtasks. The whole project is 10 hours
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.IN_PROGRESS, START, DEADLINE);
        Task sketch = new Task(1, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 16, START, WorkStatus.NOT_STARTED);
        Task subtask1 = new Task(101, DESIGN_SUBPROJECT_ID, 1, "Skitse af kurven", null, 1, START, WorkStatus.NOT_STARTED);
        Task subtask2 = new Task(102, DESIGN_SUBPROJECT_ID, 1, "Skitse af betaling", null, 3, START, WorkStatus.NOT_STARTED);
        Task userTest = new Task(2, DESIGN_SUBPROJECT_ID, null, USER_TEST_TASK_NAME, null, 6, START, WorkStatus.NOT_STARTED);

        List<TaskOverview> tasks = new ArrayList<>();
        tasks.add(new TaskOverview(sketch, List.of(leaf(subtask1), leaf(subtask2)), 4, 4, null));
        tasks.add(new TaskOverview(userTest, new ArrayList<>(), 6, 6, null));
        List<SubProjectOverview> subProjects = new ArrayList<>();
        subProjects.add(new SubProjectOverview(subProject, tasks, 10, 10, null));

        when(projectService.getProject(PROJECT_ID)).thenReturn(project);
        givenOverview(subProjects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists(ProjectController.OVERVIEW))
                .andExpect(content().string(containsString("10 timer")))
                .andExpect(content().string(containsString(SKETCH_TASK_NAME)))
                .andExpect(content().string(containsString("(sum af delopgaver)")))
                .andExpect(content().string(containsString("↳ Skitse af kurven")))
                .andExpect(content().string(containsString(USER_TEST_TASK_NAME)));
    }

    /**
     * US13: a task with an assignee shows the employee's initials and full name; a task without shows a dash.
     */
    @Test
    void detail_taskWithAssignee_showsAssignee() throws Exception {
        // Arrange: Mads is assigned to the sketch task; the user test task has nobody
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, START, DEADLINE);
        Task sketch = new Task(1, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 16, START, WorkStatus.NOT_STARTED);
        Task userTest = new Task(2, DESIGN_SUBPROJECT_ID, null, USER_TEST_TASK_NAME, null, 6, START, WorkStatus.NOT_STARTED);
        List<TaskOverview> tasks = List.of(new TaskOverview(sketch, List.of(), 16, 16, null), new TaskOverview(userTest, List.of(), 6, 6, null));
        List<SubProjectOverview> subProjects = List.of(new SubProjectOverview(subProject, tasks, 22, 22, null));
        User mads = new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);

        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE));
        givenOverview(subProjects);
        when(taskService.getAssigneesByTaskId(subProjects)).thenReturn(Map.of(1, List.of(mads)));

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", EMPLOYEE_ID))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(EMPLOYEE_NAME)))
                .andExpect(content().string(containsString(">MM<")))
                .andExpect(content().string(containsString("<span class=\"text-muted\">–</span>")));
    }

    /**
     * A subproject without tasks → "Ingen opgaver endnu." and 0 hours.
     */
    @Test
    void detail_subProjectWithoutTasks_showsEmptyTextAndZeroHours() throws Exception {
        // Arrange
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, START, DEADLINE);
        List<SubProjectOverview> subProjects = new ArrayList<>();
        subProjects.add(new SubProjectOverview(subProject, new ArrayList<>(), 0, 0, null));
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE));
        givenOverview(subProjects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                .andExpect(content().string(containsString("Ingen opgaver endnu.")))
                .andExpect(content().string(containsString("0 timer")));
    }

    /**
     * A manager sees "+ Opgave" on each subproject, linking to the task form.
     */
    @Test
    void detail_manager_showsCreateTaskButton() throws Exception {
        // Arrange
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.NOT_STARTED, START, DEADLINE);
        List<SubProjectOverview> subProjects = new ArrayList<>();
        subProjects.add(new SubProjectOverview(subProject, new ArrayList<>(), 0, 0, null));
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE));
        givenOverview(subProjects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("href=\"/subprojects/" + DESIGN_SUBPROJECT_ID + "/tasks/new\"")));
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
     * A manager sees "Medarbejdere" in the sidebar, linking to the employee list.
     */
    @Test
    void list_manager_sidebarShowsEmployeesLink() throws Exception {
        // Arrange: getProjects returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(ProjectController.LIST_PATH).sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("href=\"" + UserController.LIST_EMPLOYEES_PATH + "\"")));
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
                .andExpect(content().string(not(containsString("href=\"" + UserController.LIST_EMPLOYEES_PATH + "\""))));
    }

    // ---------- only managers create projects ----------

    /**
     * An employee opens the create form → the 403 page.
     */
    @Test
    void showCreateForm_employee_shows403Page() throws Exception {
        // Arrange: the real RoleCheck refuses this role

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
        // Arrange: the real RoleCheck refuses this role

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
        List<SubProjectOverview> subProjects = new ArrayList<>();
        subProjects.add(new SubProjectOverview(new SubProject(10, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.IN_PROGRESS, START, START.plusDays(14)), new ArrayList<>(), 0, 0, null));
        when(projectService.getProject(PROJECT_ID)).thenReturn(project);
        givenOverview(subProjects);

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ProjectController.DETAIL_VIEW))
                .andExpect(model().attribute(ProjectController.PROJECT, project))
                .andExpect(model().attributeExists(ProjectController.OVERVIEW))
                .andExpect(content().string(containsString(DESIGN_SUBPROJECT_NAME)));
    }

    /**
     * A project without subprojects → its page says "Ingen delprojekter endnu."
     */
    @Test
    void detail_noSubProjects_showsEmptyText() throws Exception {
        // Arrange: the overview has no subprojects (the default from givenEmptyOverview)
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
        verifyNoInteractions(taskService);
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
        verifyNoInteractions(projectService, taskService);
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

    // =====================================================================
    // US7: edit panels on the project page
    // =====================================================================

    /**
     * The project with one subproject holding task 1 and its subtask 101; returns the overviews it shows.
     */
    private List<SubProjectOverview> givenProjectWithTaskAndSubtask() {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.IN_PROGRESS, START, DEADLINE);
        Task sketch = new Task(1, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 16, DEADLINE, WorkStatus.NOT_STARTED);
        Task subtask = new Task(101, DESIGN_SUBPROJECT_ID, 1, "Skitse af kurven", null, 6, START, WorkStatus.NOT_STARTED);
        List<SubProjectOverview> subProjects =
                List.of(new SubProjectOverview(subProject, List.of(new TaskOverview(sketch, List.of(leaf(subtask)), 6, 6, null)), 6, 6, null));
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE));
        givenOverview(subProjects);
        return subProjects;
    }

    /**
     * ?editProject=true → the project's panel with its current values, posting to the update route.
     */
    @Test
    void detail_editProject_showsProjectPanelWithValues() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editProject", "true")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attributeExists(ProjectController.EDIT_PROJECT))
                .andExpect(content().string(containsString("Rediger projekt")))
                .andExpect(content().string(containsString("value=\"" + PROJECT_NAME + "\"")))
                .andExpect(content().string(containsString("action=\"/projects/" + PROJECT_ID + "/update\"")))
                .andExpect(content().string(containsString("<button class=\"btn btn--primary\" type=\"submit\">Gem</button>")));
    }

    /**
     * ?editSubProject=<id> → that subproject's panel with its name and the project's period as the date limits.
     */
    @Test
    void detail_editSubProject_showsSubProjectPanel() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editSubProject", String.valueOf(DESIGN_SUBPROJECT_ID))
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(ProjectController.EDIT_SUB_PROJECT, hasProperty("id", is(DESIGN_SUBPROJECT_ID))))
                .andExpect(content().string(containsString("Rediger: " + DESIGN_SUBPROJECT_NAME)))
                .andExpect(content().string(containsString("action=\"/subprojects/" + DESIGN_SUBPROJECT_ID + "/update\"")));
    }

    /**
     * ?editTask=<a subtask> → the task panel with the subtask's values and its parent task shown as a fact.
     */
    @Test
    void detail_editSubtask_showsTaskPanelWithParent() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editTask", "101")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(ProjectController.EDIT_TASK, hasProperty("id", is(101))))
                .andExpect(model().attribute(ProjectController.EDIT_TASK_PARENT, hasProperty("id", is(1))))
                .andExpect(content().string(containsString("Rediger: Skitse af kurven")))
                .andExpect(content().string(containsString("Delopgave af")))
                .andExpect(content().string(containsString("name=\"hours\"")))
                .andExpect(content().string(containsString("action=\"/tasks/101/update\"")));
    }

    /**
     * ?editTask=<a task with subtasks> → its hours are shown as the subtasks' sum, with no hours field to change.
     */
    @Test
    void detail_editTaskWithSubtasks_showsSumInsteadOfHoursField() throws Exception {
        // Arrange: task 1 has its own 16 hours, but counts as its subtask's 6
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editTask", "1")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(ProjectController.EDIT_TASK_SUM_HOURS, 6))
                .andExpect(content().string(containsString("6 timer (summen af delopgaverne)")))
                .andExpect(content().string(not(containsString("name=\"hours\""))));
    }

    /**
     * ?editTask=<an id not on this project> → the 404 page, so a panel can't show another project's task.
     */
    @Test
    void detail_editTaskNotOnProject_shows404Page() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editTask", "9999")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * An employee asks for an edit panel → the 403 page.
     */
    @Test
    void detail_editTask_employee_shows403Page() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editTask", "1")
                        .sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * A manager sees the project's and the subproject's edit buttons, and task and subtask names as links to their panels.
     */
    @Test
    void detail_manager_showsEditLinks() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("editProject=true")))
                .andExpect(content().string(containsString("editSubProject=" + DESIGN_SUBPROJECT_ID)))
                .andExpect(content().string(containsString("editTask=1")))
                .andExpect(content().string(containsString("editTask=101")));
    }

    /**
     * An employee sees the project page with no edit buttons, and task names as plain text.
     */
    @Test
    void detail_employee_hidesEditLinks() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID)
                        .sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(SKETCH_TASK_NAME)))
                .andExpect(content().string(not(containsString("Rediger"))))
                .andExpect(content().string(not(containsString("editTask=1"))));
    }

    // ---------- US7: update (POST) ----------

    /**
     * Valid panel → the service gets the id from the URL and the values, then back to the project page with a flash.
     */
    @Test
    void update_validInput_callsServiceAndRedirectsToProjectWithFlash() throws Exception {
        // Act
        mockMvc.perform(post(ProjectController.UPDATE_PATH, PROJECT_ID)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", "Nyt navn")
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.toString()))
                // Assert
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID))
                .andExpect(flash().attribute(ProjectController.FLASH, ProjectController.UPDATED));

        ArgumentCaptor<Project> form = ArgumentCaptor.forClass(Project.class);
        verify(projectService).update(eq(Role.MANAGER), eq(PROJECT_ID), form.capture());
        assertEquals("Nyt navn", form.getValue().getName());
        assertEquals(DEADLINE, form.getValue().getDeadline());
    }

    /**
     * A rule is broken → back to the project page with the panel open and the service's message as an error.
     */
    @Test
    void update_ruleBroken_reopensPanelWithMessage() throws Exception {
        // Arrange
        doThrow(new InvalidInputException("Delprojektet 'Design' ligger uden for den nye periode. Ret det først."))
                .when(projectService).update(eq(Role.MANAGER), eq(PROJECT_ID), any());

        // Act + Assert
        mockMvc.perform(post(ProjectController.UPDATE_PATH, PROJECT_ID)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", PROJECT_NAME)
                        .param("startDate", START.toString())
                        .param("deadline", START.toString()))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID + "?editProject=true"))
                .andExpect(flash().attribute(ProjectController.ERROR,
                        "Delprojektet 'Design' ligger uden for den nye periode. Ret det først."));
    }

    /**
     * An unreadable date → the panel opens again with the date message, and the service never updates.
     */
    @Test
    void update_malformedDate_reopensPanelAndNeverUpdates() throws Exception {
        // Act + Assert
        mockMvc.perform(post(ProjectController.UPDATE_PATH, PROJECT_ID)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", PROJECT_NAME)
                        .param("startDate", "ikke-en-dato")
                        .param("deadline", DEADLINE.toString()))
                .andExpect(redirectedUrl("/projects/" + PROJECT_ID + "?editProject=true"))
                .andExpect(flash().attribute(ProjectController.ERROR, ProjectController.INVALID_DATE));
        verify(projectService, never()).update(any(), anyInt(), any());
    }

    /**
     * An employee posts the panel anyway (e.g. by hand) → the 403 page, and nothing is updated.
     */
    @Test
    void update_employee_shows403PageAndUpdatesNothing() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(post(ProjectController.UPDATE_PATH, PROJECT_ID)
                        .sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", PROJECT_NAME)
                        .param("startDate", START.toString())
                        .param("deadline", DEADLINE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        verify(projectService, never()).update(any(), anyInt(), any());
    }

    /**
     * After a broken rule the project page shows the error message from the flash.
     */
    @Test
    void detail_withErrorFlash_showsErrorMessage() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editProject", "true")
                        .flashAttr(ProjectController.ERROR, "Vælg en deadline.")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vælg en deadline.")));
    }

    // =====================================================================
    // "Færdig" goes bottom-up (decision log): hints on the project page
    // =====================================================================

    /**
     * A task's edit panel with an open subtask → a hint that it can't be set to Færdig yet.
     */
    @Test
    void detail_editTaskWithOpenSubtask_showsDoneHint() throws Exception {
        // Arrange: task 1's subtask 101 is not started
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editTask", "1")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(ProjectController.EDIT_TASK_OPEN_SUBTASKS, 1))
                .andExpect(content().string(containsString("når alle delopgaver er færdige (1 mangler)")));
    }

    /**
     * A task that is "Færdig" → no "+ Delopgave" button on its row.
     */
    @Test
    void detail_doneTask_hidesAddSubtaskButton() throws Exception {
        // Arrange: one subproject with a finished task and no subtasks
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.IN_PROGRESS, START, DEADLINE);
        Task done = new Task(1, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 16, DEADLINE, WorkStatus.DONE);
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE));
        givenOverview(List.of(new SubProjectOverview(subProject, List.of(new TaskOverview(done, List.of(), 16, 0, null)), 16, 0, null)));   // Færdig: nothing left

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/tasks/1/subtasks/new"))));
    }

    // =====================================================================
    // US10: hours per day on the project page
    // =====================================================================

    /**
     * The project with one subproject holding task 1 and its subtask 101, with an hours-per-day value on every level.
     */
    private void givenTreeWithDailyNeeds(DailyNeed projectNeed, DailyNeed subProjectNeed,
                                         DailyNeed taskNeed, DailyNeed subtaskNeed) {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.IN_PROGRESS, START, DEADLINE);
        Task sketch = new Task(1, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 16, DEADLINE, WorkStatus.NOT_STARTED);
        Task subtask = new Task(101, DESIGN_SUBPROJECT_ID, 1, "Skitse af kurven", null, 6, START, WorkStatus.NOT_STARTED);
        TaskOverview subtaskOverview = new TaskOverview(subtask, List.of(), 6, 6, subtaskNeed);
        TaskOverview task = new TaskOverview(sketch, List.of(subtaskOverview), 6, 6, taskNeed);
        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE));
        givenOverview(List.of(new SubProjectOverview(subProject, List.of(task), 6, 6, subProjectNeed)), projectNeed);
    }

    /** The project page gets the project's overview from ProjectOverviewService, built from the project. */
    @Test
    void detail_putsOverviewInModel() throws Exception {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE);
        ProjectOverview overview = new ProjectOverview(project, List.of(), 0, 0, DailyNeed.nothingLeft());
        when(projectService.getProject(PROJECT_ID)).thenReturn(project);
        when(projectOverviewService.getProjectOverview(project)).thenReturn(overview);

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(ProjectController.OVERVIEW, overview));
    }

    /**
     * The project page shows the hours per day on every level: the project's card, the subproject's head,
     * and a "Pr. dag" column for the task and its subtask.
     */
    @Test
    void detail_showsDailyNeedOnEveryLevel() throws Exception {
        // Arrange
        givenTreeWithDailyNeeds(DailyNeed.perDay(2.0), DailyNeed.perDay(3.0), DailyNeed.perDay(4.0), DailyNeed.perDay(1.5));

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Dagligt behov")))
                .andExpect(content().string(containsString("Pr. dag")))
                .andExpect(content().string(containsString("2,0 t/dag")))   // project
                .andExpect(content().string(containsString("3,0 t/dag")))   // subproject
                .andExpect(content().string(containsString("4,0 t/dag")))   // task 1
                .andExpect(content().string(containsString("1,5 t/dag")));  // subtask 101
    }

    /**
     * A task past its deadline with work left shows "Overskredet" in red; a subtask with nothing left shows "–".
     */
    @Test
    void detail_overdueTask_showsOverdueInRedAndDoneSubtaskDash() throws Exception {
        // Arrange
        givenTreeWithDailyNeeds(null, null, DailyNeed.overdue(), DailyNeed.nothingLeft());

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).sessionAttr("userId", MANAGER_ID))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span class=\"text-danger\">Overskredet</span>")))
                .andExpect(content().string(containsString("<span>–</span>")));
    }
    // US8: the delete dialog on the project page
    // =====================================================================

    /**
     * ?deleteProject=true → a dialog with the project's name, the warning, and a delete button that works.
     */
    @Test
    void detail_deleteProject_showsDialogWithWarning() throws Exception {
        // Arrange: one subproject with task 1 and its subtask 101
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("deleteProject", "true")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attributeExists(ProjectController.TO_DELETE))
                .andExpect(content().string(containsString("Slet projekt " + PROJECT_NAME + "?")))
                .andExpect(content().string(containsString("Alt herunder slettes også.")))
                .andExpect(content().string(containsString("action=\"/projects/" + PROJECT_ID + "/delete\"")))
                .andExpect(content().string(containsString("<button class=\"btn btn--danger\" type=\"submit\">Slet projekt</button>")));
    }

    /**
     * ?deleteSubProject=<id> → a dialog for the subproject that posts to its delete route.
     */
    @Test
    void detail_deleteSubProject_showsDialog() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("deleteSubProject", String.valueOf(DESIGN_SUBPROJECT_ID))
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Slet delprojekt " + DESIGN_SUBPROJECT_NAME + "?")))
                .andExpect(content().string(containsString("action=\"/subprojects/" + DESIGN_SUBPROJECT_ID + "/delete\"")));
    }

    /**
     * ?deleteTask=<a task> → a dialog for the task that posts to its delete route.
     */
    @Test
    void detail_deleteTask_showsDialog() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("deleteTask", "1")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Slet opgave " + SKETCH_TASK_NAME + "?")))
                .andExpect(content().string(containsString("action=\"/tasks/1/delete\"")));
    }

    /**
     * ?deleteTask=<a subtask> → a dialog for just the subtask, and "Annuller" goes back to its edit panel.
     */
    @Test
    void detail_deleteSubtask_showsDialogAndCancelGoesBackToPanel() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("deleteTask", "101")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Slet delopgave Skitse af kurven?")))
                .andExpect(content().string(containsString("href=\"/projects/" + PROJECT_ID + "?editTask=101\"")));
    }

    /**
     * A subtask's edit panel → a "Slet delopgave" link that opens its delete dialog.
     */
    @Test
    void detail_editSubtask_showsDeleteLink() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editTask", "101")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Slet delopgave")))
                .andExpect(content().string(containsString("deleteTask=101")));
    }

    /**
     * ?deleteTask=<an id not on this project> → the 404 page.
     */
    @Test
    void detail_deleteTaskNotOnProject_shows404Page() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("deleteTask", "9999")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * An employee asks for a delete dialog → the 403 page.
     */
    @Test
    void detail_deleteProject_employee_shows403Page() throws Exception {
        // Arrange
        givenProjectWithTaskAndSubtask();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("deleteProject", "true")
                        .sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }


    // ---------- US8: delete (POST) ----------

    /**
     * A manager confirms the dialog → the service deletes the project, and the user lands on the list with a flash.
     */
    @Test
    void delete_manager_callsServiceAndRedirectsToListWithFlash() throws Exception {
        // Act
        mockMvc.perform(post(ProjectController.DELETE_PATH, PROJECT_ID)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(redirectedUrl(ProjectController.LIST_PATH))
                .andExpect(flash().attribute(ProjectController.FLASH, ProjectController.DELETED));
        verify(projectService).delete(Role.MANAGER, PROJECT_ID);
    }

    /**
     * An employee posts to the delete path → the 403 page, because the service throws ForbiddenException.
     */
    @Test
    void delete_employee_shows403Page() throws Exception {
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(projectService).delete(Role.EMPLOYEE, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(ProjectController.DELETE_PATH, PROJECT_ID)
                        .sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * An id no project has → the 404 page, because the service throws NotFoundException.
     */
    @Test
    void delete_unknownId_shows404Page() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Projektet findes ikke."))
                .when(projectService).delete(Role.MANAGER, 9999);

        // Act + Assert
        mockMvc.perform(post(ProjectController.DELETE_PATH, 9999)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    // =====================================================================
    // US15: the competence a task requires
    // =====================================================================

    private static final Competence UX_DESIGN = new Competence(2, "UX-design");
    private static final Competence FRONTEND = new Competence(3, "Frontend");

    /**
     * Task 1 requires UX-design and has Mads assigned, who lacks it; returns the overviews the page shows.
     * The list holds UX-design and Frontend.
     */
    private List<SubProjectOverview> givenTaskRequiringUxWithMadsAssigned() {
        SubProject subProject = new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME,
                WorkStatus.IN_PROGRESS, START, DEADLINE);
        Task sketch = new Task(1, DESIGN_SUBPROJECT_ID, null, SKETCH_TASK_NAME, null, 16, DEADLINE, WorkStatus.NOT_STARTED);
        sketch.setCompetenceId(UX_DESIGN.getId());
        List<SubProjectOverview> subProjects =
                List.of(new SubProjectOverview(subProject, List.of(new TaskOverview(sketch, List.of(), 16, 16, null)), 16, 16, null));
        Map<Integer, List<User>> assignees =
                Map.of(1, List.of(new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE)));

        when(projectService.getProject(PROJECT_ID))
                .thenReturn(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, PROJECT_DESCRIPTION, START, DEADLINE));
        givenOverview(subProjects);
        when(taskService.getAssigneesByTaskId(subProjects)).thenReturn(assignees);
        lenient().when(userService.getCompetenceList(Role.MANAGER)).thenReturn(List.of(UX_DESIGN, FRONTEND));
        lenient().when(taskService.findLackingCompetenceByTaskId(subProjects, assignees))
                .thenReturn(Map.of(1, Set.of(EMPLOYEE_ID)));
        return subProjects;
    }

    /** A manager sees the task's competence as a chip, and Mads's avatar marked because he lacks it. */
    @Test
    void detail_manager_showsCompetenceChipAndWarningOnAssignee() throws Exception {
        // Arrange
        givenTaskRequiringUxWithMadsAssigned();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(ProjectController.LACKING_COMPETENCE, Map.of(1, Set.of(EMPLOYEE_ID))))
                .andExpect(content().string(containsString("title=\"Kræver kompetencen UX-design\">UX-design</span>")))
                .andExpect(content().string(containsString("class=\"avatar avatar--warning\"")))
                .andExpect(content().string(containsString(EMPLOYEE_NAME + ", mangler opgavens kompetence")));
    }

    /** An employee sees the page as before: no chip, no warning, and the list is never fetched. */
    @Test
    void detail_employee_hidesCompetenceAndWarnings() throws Exception {
        // Arrange
        givenTaskRequiringUxWithMadsAssigned();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID)
                        .sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attributeDoesNotExist(ProjectController.COMPETENCES, ProjectController.LACKING_COMPETENCE))
                .andExpect(content().string(not(containsString("Kræver kompetencen"))))
                .andExpect(content().string(not(containsString("avatar--warning"))));
        verify(userService, never()).getCompetenceList(any());
        verify(taskService, never()).findLackingCompetenceByTaskId(any(), any());
    }

    /** The edit panel for task 1 → the competence select with UX-design chosen, and "Ingen" as the first option. */
    @Test
    void detail_editTask_preselectsTheTasksCompetence() throws Exception {
        // Arrange
        givenTaskRequiringUxWithMadsAssigned();

        // Act
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID).param("editTask", "1")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"competenceId\"")))
                .andExpect(content().string(containsString("<option value=\"\">Ingen</option>")))
                .andExpect(content().string(containsString("<option value=\"2\" selected=\"selected\">UX-design</option>")))
                .andExpect(content().string(containsString("<option value=\"3\">Frontend</option>")));
    }

    // ---------- F2: another manager's project ----------

    /** Another manager opens the project page → the 404 page, and the project is never loaded. */
    @Test
    void detail_otherManager_shows404Page() throws Exception {
        // Arrange: the project isn't this manager's
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(get(ProjectController.DETAIL_PATH, PROJECT_ID)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
        verify(projectService, never()).getProject(anyInt());
    }

    /** Another manager changes the project → the 404 page, and nothing is updated. */
    @Test
    void update_otherManager_shows404PageAndUpdatesNothing() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(ProjectController.UPDATE_PATH, PROJECT_ID)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER)
                        .param("name", PROJECT_NAME))
                .andExpect(status().isNotFound());
        verify(projectService, never()).update(any(), anyInt(), any());
    }

    /** Another manager deletes the project → the 404 page, and nothing is deleted. */
    @Test
    void delete_otherManager_shows404PageAndDeletesNothing() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Projektet findes ikke.")).when(projectService).requireAccess(OTHER_MANAGER_ID, Role.MANAGER, PROJECT_ID);

        // Act + Assert
        mockMvc.perform(post(ProjectController.DELETE_PATH, PROJECT_ID)
                        .sessionAttr("userId", OTHER_MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound());
        verify(projectService, never()).delete(any(), anyInt());
    }
}
