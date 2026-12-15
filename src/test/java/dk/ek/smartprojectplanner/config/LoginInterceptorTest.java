package dk.ek.smartprojectplanner.config;

import dk.ek.smartprojectplanner.controller.HomeController;
import dk.ek.smartprojectplanner.service.HealthService;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.ProjectOverviewService;
import dk.ek.smartprojectplanner.service.UserService;
import dk.ek.smartprojectplanner.service.WorkloadService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Tests the login rule through a protected page (/): logged out → login page, logged in → let through to the controller. */
@WebMvcTest(HomeController.class)
class LoginInterceptorTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HealthService healthService;

    @MockitoBean
    private ProjectService projectService;

    @MockitoBean
    private ProjectOverviewService projectOverviewService;

    // US16: HomeController needs them for the dashboard's workload; only a manager gets it, so these tests never use them
    @MockitoBean
    private UserService userService;

    @MockitoBean
    private WorkloadService workloadService;

    @Test
    void protectedPage_notLoggedIn_redirectsToLogin() throws Exception {
        // Act + Assert
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void protectedPage_loggedIn_reachesController() throws Exception {
        // Arrange: logged in. "/" shows the dashboard, so getting the dashboard (not /login)
        // proves the interceptor let the request through to HomeController

        // Act + Assert
        mockMvc.perform(get("/").sessionAttr("userId", MANAGER_ID).sessionAttr("userName", MANAGER_NAME))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"));
    }

    /**
     * Potential ideas for additional tests:
     * static files: GET /css/style.css is not redirected when logged out (the /css/** exclusion)
     * unknown paths: a page that doesn't exist also redirects to /login when logged-out
     * session: a session without "userId" is treated as logged out
     */
}