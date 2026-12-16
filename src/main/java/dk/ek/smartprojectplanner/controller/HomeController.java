package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.service.HealthService;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.service.ProjectOverviewService;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.UserService;
import dk.ek.smartprojectplanner.service.WorkloadService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttribute;

import java.util.List;

/**
 * The front page (the dashboard, US12) and the health check.
 * For a manager the dashboard also shows the week's workload per employee and competence (US16);
 * for an employee, their own week and the projects they have tasks in.
 * The health check is public, so monitoring can use it.
 */
@Controller
public class HomeController {

    static final String HEALTH_PATH = "/health";
    static final String DASHBOARD_VIEW = "dashboard";
    static final String PROJECT_OVERVIEWS = "projectOverviews";   // each project with its total hours and hours per day
    static final String WORKLOAD = "workload";                    // US16: the week's workload; managers only
    static final String MY_WEEK = "myWeek";                       // US16: an employee's own week

    private final HealthService healthService;
    private final ProjectService projectService;
    private final ProjectOverviewService projectOverviewService;
    private final UserService userService;
    private final WorkloadService workloadService;

    /**
     * Creates the controller with the services it needs.
     *
     * @param healthService          the service that checks the database
     * @param projectService         the service that lists the user's projects
     * @param projectOverviewService works out each project's total hours and hours per day
     * @param userService            lists the employees with their competences and weekly hours (US16)
     * @param workloadService        works out the week's workload (US16)
     */
    public HomeController(HealthService healthService, ProjectService projectService,
                          ProjectOverviewService projectOverviewService, UserService userService,
                          WorkloadService workloadService) {
        this.healthService = healthService;
        this.projectService = projectService;
        this.projectOverviewService = projectOverviewService;
        this.userService = userService;
        this.workloadService = workloadService;
    }

    /**
     * The front page: the dashboard with the logged-in user's projects (US12). For one ISO week
     * ({@code /?uge=3&aar=2027}, or the current week without them, or with a past or invalid week),
     * a manager also gets everyone's workload and an employee their own week (US16).
     * A manager's projects are the ones they manage; an employee's are the ones they have tasks in.
     *
     * @param userId   the logged-in user's id, from the session
     * @param userRole the logged-in user's role, from the session; only a manager gets the workload
     * @param week     the ISO week number from {@code ?uge}, as text, so "abc" gives the current week, not an error page
     * @param year     the ISO week-based year from {@code ?aar}, as text for the same reason
     * @param model    gets the projects, each project's total hours and hours per day, and the workload
     *                 for a manager or "Min uge" for an employee
     * @return the dashboard template
     */
    @GetMapping("/")
    public String index(@SessionAttribute("userId") int userId,
                        @SessionAttribute(name = "userRole", required = false) Role userRole,
                        @RequestParam(name = "uge", required = false) String week,
                        @RequestParam(name = "aar", required = false) String year,
                        Model model) {
        List<Project> projects = projectService.getProjectsFor(userId, userRole);
        model.addAttribute(ProjectController.PROJECTS, projects);
        model.addAttribute(PROJECT_OVERVIEWS, projectOverviewService.getProjectOverviews(projects));
        if (userRole == Role.MANAGER) {
            List<User> employees = userService.getEmployees(userRole);
            model.addAttribute(WORKLOAD, workloadService.getWeek(userRole, employees, toNumber(week), toNumber(year)));
        } else if (userRole == Role.EMPLOYEE) {
            model.addAttribute(MY_WEEK, workloadService.getMyWeek(userId, toNumber(week), toNumber(year)));
        }
        return DASHBOARD_VIEW;
    }

    /** Whole digits as a number; anything else (empty, text, too long) as null, which the service reads as "this week". */
    private static Integer toNumber(String text) {
        if (text == null || !text.matches("\\d{1,4}")) {
            return null;
        }
        return Integer.valueOf(text);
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