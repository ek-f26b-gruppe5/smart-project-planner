package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.service.HealthService;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.TaskService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttribute;

import java.util.List;

/**
 * The front page (the dashboard, US12) and the health check.
 * The health check is public, so monitoring can use it.
 */
@Controller
public class HomeController {

    static final String HEALTH_PATH = "/health";
    static final String DASHBOARD_VIEW = "dashboard";
    static final String PROJECT_SUMMARIES = "projectSummaries";   // project id → total hours and hours per day

    private final HealthService healthService;
    private final ProjectService projectService;
    private final TaskService taskService;

    /**
     * Creates the controller with the services it needs.
     *
     * @param healthService  the service that checks the database
     * @param projectService the service that lists the user's projects
     * @param taskService    computes each project's total hours
     */
    public HomeController(HealthService healthService, ProjectService projectService, TaskService taskService) {
        this.healthService = healthService;
        this.projectService = projectService;
        this.taskService = taskService;
    }

    /**
     * The front page: the dashboard with all the logged-in user's projects (US12).
     *
     * @param userId the logged-in user's id, from the session
     * @param model  gets the list of projects and each project's total hours and hours per day
     * @return the dashboard template
     */
    @GetMapping("/")
    public String index(@SessionAttribute("userId") int userId, Model model) {
        List<Project> projects = projectService.getProjects(userId);
        model.addAttribute(ProjectController.PROJECTS, projects);
        model.addAttribute(PROJECT_SUMMARIES, taskService.getProjectSummaries(projects));
        return DASHBOARD_VIEW;
    }

    /**
     * Health check for monitoring (e.g. curl in the standup workflow). Public, no login needed.
     *
     * @return "OK" if the database answers, otherwise "ERROR", as plain text
     */
    @GetMapping(HEALTH_PATH)
    @ResponseBody
    public String health() {
        return healthService.databaseStatus();
    }
}