package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.CompetenceLoad;
import dk.ek.smartprojectplanner.model.DailyNeed;
import dk.ek.smartprojectplanner.model.EmployeeLoad;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.MyTask;
import dk.ek.smartprojectplanner.model.MyWeek;
import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.ProjectSummary;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.TaskWarning;
import dk.ek.smartprojectplanner.model.Workload;
import dk.ek.smartprojectplanner.service.HealthService;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.TaskService;
import dk.ek.smartprojectplanner.service.UserService;
import dk.ek.smartprojectplanner.service.WorkloadService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Web tests for HomeController: the front page and the public health check. */
@WebMvcTest(HomeController.class)
class HomeControllerTest {
    @Autowired
    MockMvc mockMvc;
    @MockitoBean
    HealthService healthService;
    @MockitoBean
    ProjectService projectService;
    @MockitoBean
    TaskService taskService;
    @MockitoBean
    UserService userService;           // US16: the employees for the workload
    @MockitoBean
    WorkloadService workloadService;   // US16: returns null unless a test stubs it, and the page then has no workload

    // ---------- dashboard TEST (User story #12 - #60) ----------

    /**
     * Logged in with one project, the front page shows the dashboard with that project.
     */
    @Test
    void index_loggedIn_showsDashboardWithProjects() throws Exception {
        // Arrange: the user has one project
        Project project = new Project();
        project.setName(PROJECT_NAME);
        project.setStartDate(START);
        project.setDeadline(DEADLINE);
        List<Project> projects = new ArrayList<>();
        projects.add(project);
        when(projectService.getProjects(MANAGER_ID)).thenReturn(projects);

        // Act + Assert
        mockMvc.perform(get("/").sessionAttr("userId", MANAGER_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(HomeController.DASHBOARD_VIEW))
                .andExpect(model().attribute(ProjectController.PROJECTS, projects))
                .andExpect(content().string(containsString(PROJECT_NAME)));
    }

    /**
     * US9 and US10: each project on the dashboard shows its total estimated hours and its hours per day.
     */
    @Test
    void index_projectWithHours_showsTotalHoursAndDailyNeed() throws Exception {
        // Arrange: one project of 18 hours, 3,5 hours per day
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE);
        List<Project> projects = new ArrayList<>();
        projects.add(project);
        Map<Integer, ProjectSummary> summaries = new HashMap<>();
        summaries.put(PROJECT_ID, new ProjectSummary(18, DailyNeed.perDay(3.5)));
        when(projectService.getProjects(MANAGER_ID)).thenReturn(projects);
        when(taskService.getProjectSummaries(projects)).thenReturn(summaries);

        // Act
        mockMvc.perform(get("/").sessionAttr("userId", MANAGER_ID))
                // Assert
                .andExpect(model().attribute(HomeController.PROJECT_SUMMARIES, summaries))
                .andExpect(content().string(containsString("18 t")))
                .andExpect(content().string(containsString("3,5 t/dag")));
    }

    /**
     * US10: a project whose deadline has passed with work left shows "Overskredet" in red.
     */
    @Test
    void index_overdueProject_showsOverdueInRed() throws Exception {
        // Arrange
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE);
        List<Project> projects = new ArrayList<>();
        projects.add(project);
        Map<Integer, ProjectSummary> summaries = new HashMap<>();
        summaries.put(PROJECT_ID, new ProjectSummary(18, DailyNeed.overdue()));
        when(projectService.getProjects(MANAGER_ID)).thenReturn(projects);
        when(taskService.getProjectSummaries(projects)).thenReturn(summaries);

        // Act
        mockMvc.perform(get("/").sessionAttr("userId", MANAGER_ID))
                // Assert
                .andExpect(content().string(containsString("text-danger")))
                .andExpect(content().string(containsString("Overskredet")));
    }

    /**
     * Logged in with no projects, the dashboard still shows and says there are none.
     */
    @Test
    void index_noProjects_showsEmptyDashboard() throws Exception {
        // Arrange: the user has no projects
        when(projectService.getProjects(MANAGER_ID)).thenReturn(new ArrayList<>());

        // Act + Assert
        mockMvc.perform(get("/").sessionAttr("userId", 1))
                .andExpect(status().isOk())
                .andExpect(view().name(HomeController.DASHBOARD_VIEW))
                .andExpect(content().string(containsString("Du har ingen projekter endnu.")));
    }

    // ---------- health check ----------

    /**
     * Not logged in, the health check still answers "OK" as plain text.
     */
    @Test
    void health_notLoggedIn_returnsStatusAsText() throws Exception {
        // Arrange: no session, the database answers
        when(healthService.databaseStatus()).thenReturn("OK");

        // Act + Assert
        mockMvc.perform(get(HomeController.HEALTH_PATH))
                .andExpect(status().isOk())
                .andExpect(content().string("OK"));
    }

    /**
     * The database is down → the health check answers "ERROR", still with status 200.
     */
    @Test
    void health_databaseDown_returnsError() throws Exception {
        // Arrange
        when(healthService.databaseStatus()).thenReturn("ERROR");

        // Act + Assert
        mockMvc.perform(get(HomeController.HEALTH_PATH))
                .andExpect(content().string("ERROR"));
    }

    // ---------- US16: the week's workload ----------

    /**
     * A manager with a workload for week 52: Mads is over capacity and comes first, Carla has room,
     * UX-design is short, and "Nyt designsystem" has nobody assigned → both cards, the warnings,
     * the key number naming Mads, and "Kræver handling" with Carla suggested and a link to the Tildel page.
     */
    @Test
    void index_manager_showsWorkloadCards() throws Exception {
        // Arrange
        EmployeeSummary mads = new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        EmployeeSummary carla = new EmployeeSummary(7, "Carla", "carla@example.com", Role.EMPLOYEE);
        LocalDate monday = LocalDate.of(2026, 12, 21);
        EmployeeLoad carlaLoad = new EmployeeLoad(carla, 10, 37);
        Competence ux = new Competence(2, "UX-design");
        Task design = new Task(9, 1, null, "Nyt designsystem", null, 100, monday.plusDays(4), SubProjectStatus.IN_PROGRESS);
        TaskWarning warning = new TaskWarning(design, ux, TaskWarning.Reason.NOBODY_ASSIGNED, List.of(carlaLoad));
        Workload workload = new Workload(monday, monday, monday.plusDays(4), true,
                Map.of(EMPLOYEE_ID, new EmployeeLoad(mads, 50, 37), 7, carlaLoad),
                List.of(new CompetenceLoad(ux, 80, 37)), List.of(warning), null);
        List<EmployeeSummary> employees = List.of(mads, carla);
        when(userService.getEmployees(Role.MANAGER)).thenReturn(employees);
        when(workloadService.getWeek(Role.MANAGER, employees, null, null)).thenReturn(workload);

        // Act
        String page = mockMvc.perform(get("/").sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Arbejdsbelastning · Uge 52")))
                .andExpect(content().string(containsString("<span>50,0 / 37,0 t</span><span class=\"visually-hidden\">, over kapacitet</span>")))
                .andExpect(content().string(containsString("Timebehov pr. kompetence · Uge 52")))
                .andExpect(content().string(containsString("<span class=\"warning-text\">43,0 t</span>")))
                .andExpect(content().string(containsString("href=\"#employee-load\">" + EMPLOYEE_NAME + "</a>")))
                .andExpect(content().string(containsString("Kræver handling · Uge 52")))
                .andExpect(content().string(containsString("<span>Ingen tildelt</span>")))
                .andExpect(content().string(containsString("<span>Carla (27,0 t fri)</span>")))
                .andExpect(content().string(containsString("href=\"/tasks/9/assignees\">Tildel →</a>")))
                .andReturn().getResponse().getContentAsString();

        // Assert: in the card, Mads, the most loaded, is listed before Carla (the key number names him above it)
        String card = page.substring(page.indexOf("Arbejdsbelastning · Uge"));
        assertTrue(card.indexOf(EMPLOYEE_NAME) < card.indexOf(">Carla<"));
    }

    // ---------- US16: an employee's "Min uge" and "Mine projekter" ----------

    /** Mads's week 52: 12,5 of 37 hours, on "Skitse af kurven" (a subtask in project 1, Frontend). */
    private static MyWeek madsWeek52() {
        EmployeeSummary mads = new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        LocalDate monday = LocalDate.of(2026, 12, 21);
        Task subtask = new Task(101, 1, 1, "Skitse af kurven", null, 6, monday.plusDays(3), SubProjectStatus.IN_PROGRESS);
        MyTask row = new MyTask(new OpenTask(subtask, monday, PROJECT_ID, PROJECT_NAME, "Frontend"), 12.5);
        return new MyWeek(monday, monday, monday.plusDays(4), false,
                new EmployeeLoad(mads, 12.5, 37), List.of(row), null);
    }

    /**
     * An employee → "Min uge" with their hours and the subtask linking to its project, their assigned projects,
     * and none of the manager's cards.
     */
    @Test
    void index_employee_showsMyWeekAndAssignedProjects() throws Exception {
        // Arrange
        when(workloadService.getMyWeek(EMPLOYEE_ID, null, null)).thenReturn(madsWeek52());
        when(projectService.getAssignedProjects(EMPLOYEE_ID))
                .thenReturn(List.of(new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE)));

        // Act
        mockMvc.perform(get("/").sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Min uge · Uge 52")))
                .andExpect(content().string(containsString("12,5 / 37,0 t denne uge")))
                .andExpect(content().string(containsString("href=\"/projects/" + PROJECT_ID + "\">↳ Skitse af kurven</a>")))
                .andExpect(content().string(containsString("<td class=\"table__cell\">12,5 t</td>")))
                .andExpect(content().string(containsString(PROJECT_NAME)))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Arbejdsbelastning · Uge"))));
        verify(projectService, never()).getProjects(anyInt());
        verify(userService, never()).getEmployees(any());
    }

    /** An employee's ?uge=3&aar=2027 → passed on to their own week. */
    @Test
    void index_employeeWeek_isPassedOn() throws Exception {
        // Arrange
        when(workloadService.getMyWeek(EMPLOYEE_ID, 3, 2027)).thenReturn(madsWeek52());

        // Act
        mockMvc.perform(get("/?uge=3&aar=2027").sessionAttr("userId", EMPLOYEE_ID).sessionAttr("userRole", Role.EMPLOYEE))
                // Assert
                .andExpect(status().isOk());
        verify(workloadService).getMyWeek(EMPLOYEE_ID, 3, 2027);
    }

    /** A manager → no "Min uge", and their own week is never looked up. */
    @Test
    void index_manager_hasNoMyWeek() throws Exception {
        // Act
        mockMvc.perform(get("/").sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Min uge"))));
        verify(workloadService, never()).getMyWeek(anyInt(), any(), any());
    }
}