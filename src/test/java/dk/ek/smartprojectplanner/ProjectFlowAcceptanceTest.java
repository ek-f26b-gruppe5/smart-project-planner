package dk.ek.smartprojectplanner;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Acceptance tests: user stories walked through the whole application, from the HTTP request through
 * the interceptor, controllers, services and repositories to the H2 database, with nothing mocked.
 * The slice tests prove each layer on its own; these prove the layers are wired together.
 * <p>
 *     The database is h2init.sql (reset before each test). Its users have no real password,
 *     so each test gives Lea and Mads one. "Today" is fixed to Monday 1 March 2027, so the
 *     hours per day don't depend on the day the tests run.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/h2init.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProjectFlowAcceptanceTest {

    private static final ZoneId COPENHAGEN = ZoneId.of("Europe/Copenhagen");
    private static final LocalDate MONDAY = LocalDate.of(2027, 3, 1);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);

    private static final String FLOW_PROJECT = "Intranet";
    private static final String FLOW_SUBPROJECT = "Analyse";
    private static final String FLOW_TASK = "Interviews med brugerne";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /** Replaces ClockConfig's clock: today is always MONDAY. */
    @TestBean
    Clock clock;

    static Clock clock() {
        return Clock.fixed(MONDAY.atStartOfDay(COPENHAGEN).toInstant(), COPENHAGEN);
    }

    /** h2init.sql stores "hash" as the password; give Lea and Mads a real BCrypt hash, so they can log in. */
    @BeforeEach
    void givenUsersCanLogIn() {
        jdbcTemplate.update("UPDATE app_user SET password_hash = ?", passwordEncoder.encode(VALID_PASSWORD));
    }

    /** Logs in through the real login form and returns the logged-in session. */
    private MockHttpSession logIn(String email) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/login").session(session)
                        .param("email", email)
                        .param("password", VALID_PASSWORD))
                .andExpect(redirectedUrl("/"));
        return session;
    }

    /** The id the database gave a row, found by its name. */
    private int idOf(String table, String name) {
        return jdbcTemplate.queryForObject("SELECT id FROM " + table + " WHERE name = ?", Integer.class, name);
    }

    // ---------- a manager plans a project (US1, US2, US3, US9, US10) ----------

    /**
     * Lea logs in, creates a project, a subproject and a task of 16 hours due Friday, and opens the project page.
     * The page shows the task, its 16 hours on every level, and 3,2 hours per day (16 hours over 5 working days).
     */
    @Test
    void manager_createsProjectSubProjectAndTask_projectPageShowsHoursAndDailyNeed() throws Exception {
        // Arrange
        MockHttpSession lea = logIn(MANAGER_EMAIL);

        // Act: create the project
        mockMvc.perform(post("/projects").session(lea)
                        .param("name", FLOW_PROJECT)
                        .param("startDate", MONDAY.toString())
                        .param("deadline", MONDAY.plusDays(30).toString()))
                .andExpect(redirectedUrl("/projects"));
        int projectId = idOf("project", FLOW_PROJECT);

        // Act: create the subproject in it
        mockMvc.perform(post("/projects/{id}/subprojects", projectId).session(lea)
                        .param("name", FLOW_SUBPROJECT)
                        .param("status", "NOT_STARTED")
                        .param("startDate", MONDAY.toString())
                        .param("deadline", MONDAY.plusDays(11).toString()))
                .andExpect(redirectedUrl("/projects/" + projectId));
        int subProjectId = idOf("sub_project", FLOW_SUBPROJECT);

        // Act: create a task of 16 hours, due Friday
        mockMvc.perform(post("/subprojects/{id}/tasks", subProjectId).session(lea)
                        .param("name", FLOW_TASK)
                        .param("hours", "16")
                        .param("deadline", FRIDAY.toString()))
                .andExpect(redirectedUrl("/projects/" + projectId));

        // Assert: the rows are in the database, under the right manager and parents
        assertEquals(MANAGER_ID, jdbcTemplate.queryForObject(
                "SELECT manager_id FROM project WHERE id = ?", Integer.class, projectId));
        assertEquals(subProjectId, jdbcTemplate.queryForObject(
                "SELECT sub_project_id FROM task WHERE name = ?", Integer.class, FLOW_TASK));

        // Assert: the project page shows the task, the hours and the hours per day
        mockMvc.perform(get("/projects/{id}", projectId).session(lea))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(FLOW_TASK)))
                .andExpect(content().string(containsString("16 timer")))
                .andExpect(content().string(containsString("3,2 t/dag")));
    }

    // ---------- access (F2) ----------

    /**
     * Lea creates a project; Mads, an employee with no task in it, opens its page → the 404 page.
     */
    @Test
    void employeeWithoutTask_opensManagersNewProject_gets404() throws Exception {
        // Arrange
        MockHttpSession lea = logIn(MANAGER_EMAIL);
        mockMvc.perform(post("/projects").session(lea)
                .param("name", FLOW_PROJECT)
                .param("startDate", MONDAY.toString())
                .param("deadline", MONDAY.plusDays(30).toString()));
        int projectId = idOf("project", FLOW_PROJECT);
        MockHttpSession mads = logIn(EMPLOYEE_EMAIL);

        // Act + Assert
        mockMvc.perform(get("/projects/{id}", projectId).session(mads))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    // ---------- login required (LoginInterceptor) ----------

    /**
     * Not logged in → every page sends the user to /login, one path per controller, so a path
     * accidentally left out of the interceptor would show here.
     */
    @ParameterizedTest(name = "{0} → /login")
    @ValueSource(strings = {
            "/",                                   // HomeController
            "/projects", "/projects/1",            // ProjectController
            "/projects/1/subprojects/new",         // SubProjectController
            "/subprojects/1/tasks/new",            // TaskController
            "/tasks/1/subtasks/new",
            "/tasks/1/assignees",
            "/employees", "/employees/new"         // UserController
    })
    void notLoggedIn_page_redirectsToLogin(String path) throws Exception {
        // Act + Assert
        mockMvc.perform(get(path))
                .andExpect(redirectedUrl("/login"));
    }

    /** Logged in → the front page is the dashboard, not a redirect to /login. */
    @Test
    void loggedIn_frontPage_showsDashboard() throws Exception {
        // Arrange
        MockHttpSession lea = logIn(MANAGER_EMAIL);

        // Act + Assert
        mockMvc.perform(get("/").session(lea))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"));
    }
}
