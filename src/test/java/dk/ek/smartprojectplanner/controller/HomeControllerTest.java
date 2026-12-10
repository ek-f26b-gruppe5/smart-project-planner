package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.model.DailyNeed;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.ProjectSummary;
import dk.ek.smartprojectplanner.service.HealthService;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.TaskService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.hamcrest.Matchers.containsString;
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

}