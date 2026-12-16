package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.InvalidLoginException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Web tests for UserController: requests through MockMvc, UserService is mocked. */
@WebMvcTest(UserController.class)
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    // The two users from TestData as the employee list sees them
    private static final User MANAGER_USER =
            new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
    private static final User EMPLOYEE_USER =
            new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);

    // ---------- login ----------

    @Test
    void showLoginPage_returnsLoginView() throws Exception {
        // Act + Assert
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"));
    }

    @Test
    void login_correctCredentials_storesUserInSessionAndRedirectsToFrontPage() throws Exception {
        // Arrange
        User user = new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
        when(userService.login(MANAGER_EMAIL, VALID_PASSWORD)).thenReturn(user);

        // Act + Assert
        mockMvc.perform(post("/login")
                        .param("email", MANAGER_EMAIL)
                        .param("password", VALID_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(request().sessionAttribute("userId", MANAGER_ID))
                .andExpect(request().sessionAttribute("userRole", Role.MANAGER));
    }

    /** A successful login gives the session a new id (F6: no session fixation). */
    @Test
    void login_correctCredentials_changesSessionId() throws Exception {
        // Arrange: a session that already has an id before the login
        when(userService.login(MANAGER_EMAIL, VALID_PASSWORD))
                .thenReturn(new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER));
        MockHttpSession session = new MockHttpSession();
        String idBeforeLogin = session.getId();

        // Act
        mockMvc.perform(post("/login").session(session)
                .param("email", MANAGER_EMAIL)
                .param("password", VALID_PASSWORD));

        // Assert
        assertNotEquals(idBeforeLogin, session.getId());
    }

    @Test
    void login_wrongCredentials_showsLoginPageWithError() throws Exception {
        // Arrange
        when(userService.login(MANAGER_EMAIL, WRONG_PASSWORD))
                .thenThrow(new InvalidLoginException("Forkert e-mail eller adgangskode"));

        // Act + Assert
        mockMvc.perform(post("/login")
                        .param("email", MANAGER_EMAIL)
                        .param("password", WRONG_PASSWORD))
                .andExpect(status().isOk())
                .andExpect(view().name("login"))
                .andExpect(model().attribute("error", "Forkert e-mail eller adgangskode"));
    }

    // ---------- /employees/new: the old address of the create form ----------

    /**
     * Not logged in → redirected to /login; the form is not a public sign-up page.
     */
    @Test
    void showEmployeeForm_notLoggedIn_redirectsToLogin() throws Exception {
        // Arrange: no session

        // Act + Assert
        mockMvc.perform(get(UserController.NEW_EMPLOYEE_PATH))
                .andExpect(redirectedUrl("/login"));
        verifyNoInteractions(userService);
    }

    /**
     * Logged in as an employee → the 403 page instead of the form.
     */
    @Test
    void showEmployeeForm_employee_shows403Page() throws Exception {
        // Arrange: the real RoleCheck refuses this role

        // Act + Assert
        mockMvc.perform(get(UserController.NEW_EMPLOYEE_PATH)
                        .sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * Logged in as a manager → redirected to the list page with the create panel open.
     */
    @Test
    void showEmployeeForm_manager_redirectsToCreatePanel() throws Exception {
        // Arrange: a manager passes RoleCheck

        // Act + Assert
        mockMvc.perform(get(UserController.NEW_EMPLOYEE_PATH)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(redirectedUrl(UserController.NEW_EMPLOYEE_PANEL));
    }

    // ---------- employee list: who may see it ----------

    /**
     * Not logged in → redirected to /login.
     */
    @Test
    void listEmployees_notLoggedIn_redirectsToLogin() throws Exception {
        // Arrange: no session

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH))
                .andExpect(redirectedUrl("/login"));
        verifyNoInteractions(userService);
    }

    /**
     * Logged in as an employee → the 403 page instead of the list.
     */
    @Test
    void listEmployees_employee_shows403Page() throws Exception {
        // Arrange
        when(userService.getEmployees(Role.EMPLOYEE))
                .thenThrow(new ForbiddenException("Du har ikke adgang til denne side."));

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    // ---------- employee list: what it shows ----------

    /**
     * A manager → the users from the service, with name, e-mail and role, and a link to the create form.
     */
    @Test
    void listEmployees_manager_showsUsersAndCreateLink() throws Exception {
        // Arrange
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(EMPLOYEE_USER, MANAGER_USER));

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(view().name(UserController.EMPLOYEE_LIST_VIEW))
                .andExpect(model().attribute(UserController.EMPLOYEES, List.of(EMPLOYEE_USER, MANAGER_USER)))
                .andExpect(content().string(containsString(EMPLOYEE_NAME)))
                .andExpect(content().string(containsString(EMPLOYEE_EMAIL)))
                .andExpect(content().string(containsString("Projektleder")))
                .andExpect(content().string(containsString("2 brugere · 1 medarbejdere")))
                .andExpect(content().string(containsString("href=\"" + UserController.NEW_EMPLOYEE_PANEL + "\"")));
    }

    /**
     * The manager's own row says "(dig)". Managers have no delete link (US19: only employees can be
     * deleted, which also covers yourself); the employee's row has one.
     */
    @Test
    void listEmployees_ownRow_isMarkedAndCannotBeDeleted() throws Exception {
        // Arrange
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(EMPLOYEE_USER, MANAGER_USER));

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString(MANAGER_NAME + " (dig)")))
                .andExpect(content().string(not(containsString("Du kan ikke slette dig selv"))))
                .andExpect(content().string(not(containsString("/employees?delete=" + MANAGER_ID + "\""))))
                .andExpect(content().string(containsString("/employees?delete=" + EMPLOYEE_ID + "\"")));
    }

    /**
     * No parameters → no create or edit panel and no delete dialog, and the service is never asked for one user.
     */
    @Test
    void listEmployees_noParams_showsNoPanelOrDialog() throws Exception {
        // Arrange: getEmployees returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(model().attributeDoesNotExist(
                        UserController.SELECTED, UserController.TO_DELETE, UserController.CREATING))
                .andExpect(content().string(not(containsString("class=\"card panel\""))))
                .andExpect(content().string(not(containsString("class=\"dialog\""))));
        verify(userService, never()).getEmployee(any(), anyInt());
    }

    /**
     * ?new=true → the panel in create mode, with an empty form.
     */
    @Test
    void listEmployees_newParam_opensCreatePanel() throws Exception {
        // Arrange: getEmployees returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(UserController.NEW_EMPLOYEE_PANEL)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(view().name(UserController.EMPLOYEE_LIST_VIEW))
                .andExpect(model().attribute(UserController.CREATING, true))
                .andExpect(model().attribute(UserController.EMPLOYEE_FORM, allOf(
                        hasProperty("name", nullValue()),
                        hasProperty("email", nullValue()),
                        hasProperty("password", nullValue()))));
    }

    /**
     * ?new=true → the rendered page has the "Ny medarbejder" panel, its form posts to /employees, and there is no edit panel.
     */
    @Test
    void listEmployees_newParam_rendersCreatePanelPostingToCreatePath() throws Exception {
        // Arrange: getEmployees returns an empty list (the mock's default)

        // Act + Assert
        mockMvc.perform(get(UserController.NEW_EMPLOYEE_PANEL)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("id=\"create-title\">Ny medarbejder<")))
                // the form must post to the controller's path (US5: IntelliJ once rewrote it to /templates/employees)
                .andExpect(content().string(containsString("action=\"" + UserController.CREATE_EMPLOYEE_PATH + "\"")))
                .andExpect(content().string(not(containsString("id=\"panel-title\""))));
    }

    /**
     * ?new=true and ?edit together → only the create panel, so two panels never fight for the space.
     */
    @Test
    void listEmployees_newAndEditParams_showsOnlyCreatePanel() throws Exception {
        // Arrange
        when(userService.getEmployee(Role.MANAGER, EMPLOYEE_ID)).thenReturn(EMPLOYEE_USER);

        // Act + Assert
        mockMvc.perform(get(UserController.NEW_EMPLOYEE_PANEL).param("edit", String.valueOf(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("id=\"create-title\"")))
                .andExpect(content().string(not(containsString("id=\"panel-title\""))));
    }

    /**
     * ?edit=&lt;id&gt; → the edit panel with that user's name and e-mail, and their row marked as selected.
     */
    @Test
    void listEmployees_editParam_showsPanelForThatUser() throws Exception {
        // Arrange
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(EMPLOYEE_USER, MANAGER_USER));
        when(userService.getEmployee(Role.MANAGER, EMPLOYEE_ID)).thenReturn(EMPLOYEE_USER);

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("edit", String.valueOf(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(model().attribute(UserController.SELECTED, EMPLOYEE_USER))
                .andExpect(content().string(containsString("Rediger: " + EMPLOYEE_NAME)))
                .andExpect(content().string(containsString("value=\"" + EMPLOYEE_EMAIL + "\"")))
                .andExpect(content().string(containsString("class=\"table__row--selected\"")));
    }

    /**
     * ?delete=&lt;id&gt; → the delete dialog with that user's name.
     */
    @Test
    void listEmployees_deleteParam_showsDialogForThatUser() throws Exception {
        // Arrange
        when(userService.getEmployee(Role.MANAGER, EMPLOYEE_ID)).thenReturn(EMPLOYEE_USER);

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("delete", String.valueOf(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(model().attribute(UserController.TO_DELETE, EMPLOYEE_USER))
                .andExpect(content().string(containsString("Slet " + EMPLOYEE_NAME + "?")));
    }

    /**
     * ?edit= with an id no user has → the 404 page.
     */
    @Test
    void listEmployees_unknownId_shows404Page() throws Exception {
        // Arrange
        when(userService.getEmployee(Role.MANAGER, UNKNOWN_USER_ID))
                .thenThrow(new NotFoundException("Medarbejderen findes ikke."));

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("edit", String.valueOf(UNKNOWN_USER_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    // ---------- create employee: submitting the form ----------

    /**
     * A manager submits valid input → the service gets the session's role and the typed fields, then redirect to the list with a confirmation.
     */
    @Test
    void createEmployee_validInput_redirectsToListWithFlash() throws Exception {
        // Arrange: createEmployee does nothing (the mock's default), so the input counts as valid

        // Act + Assert
        mockMvc.perform(post(UserController.CREATE_EMPLOYEE_PATH)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_EMPLOYEE_NAME)
                        .param("email", NEW_EMPLOYEE_EMAIL)
                        .param("password", VALID_PASSWORD))
                .andExpect(redirectedUrl(UserController.LIST_EMPLOYEES_PATH))
                .andExpect(flash().attribute(UserController.FLASH, UserController.EMPLOYEE_CREATED));
        verify(userService).createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), User.DEFAULT_WEEKLY_HOURS);
    }

    /**
     * Invalid input → the list with the create panel still open, the error, the typed name and e-mail, and no password.
     */
    @Test
    void createEmployee_invalidInput_showsListWithPanelOpenAndTypedValues() throws Exception {
        // Arrange
        doThrow(new InvalidInputException("Adgangskoden skal være mindst 8 tegn."))
                .when(userService).createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, "kort", List.of(), User.DEFAULT_WEEKLY_HOURS);
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(EMPLOYEE_USER, MANAGER_USER));

        // Act + Assert
        mockMvc.perform(post(UserController.CREATE_EMPLOYEE_PATH)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_EMPLOYEE_NAME)
                        .param("email", NEW_EMPLOYEE_EMAIL)
                        .param("password", "kort"))
                .andExpect(status().isOk())
                .andExpect(view().name(UserController.EMPLOYEE_LIST_VIEW))
                .andExpect(model().attribute(UserController.CREATING, true))
                .andExpect(model().attribute(UserController.ERROR, "Adgangskoden skal være mindst 8 tegn."))
                .andExpect(model().attribute(UserController.EMPLOYEE_FORM, allOf(
                        hasProperty("name", is(NEW_EMPLOYEE_NAME)),
                        hasProperty("email", is(NEW_EMPLOYEE_EMAIL)),
                        hasProperty("password", nullValue()))))
                // the list sits behind the panel, so it is loaded too
                .andExpect(model().attribute(UserController.EMPLOYEES, List.of(EMPLOYEE_USER, MANAGER_USER)));
    }

    /**
     * Invalid input → the rendered panel shows the error and the typed name and e-mail, and never the typed password.
     */
    @Test
    void createEmployee_invalidInput_rendersTypedValuesButNeverPassword() throws Exception {
        // Arrange: a password the page could never contain by accident
        String typedPassword = "hemmelig-kort";
        doThrow(new InvalidInputException("Adgangskoden skal være mindst 8 tegn."))
                .when(userService).createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, typedPassword, List.of(), User.DEFAULT_WEEKLY_HOURS);

        // Act + Assert
        mockMvc.perform(post(UserController.CREATE_EMPLOYEE_PATH)
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_EMPLOYEE_NAME)
                        .param("email", NEW_EMPLOYEE_EMAIL)
                        .param("password", typedPassword))
                .andExpect(content().string(containsString("Adgangskoden skal være mindst 8 tegn.")))
                .andExpect(content().string(containsString("value=\"" + NEW_EMPLOYEE_NAME + "\"")))
                .andExpect(content().string(containsString("value=\"" + NEW_EMPLOYEE_EMAIL + "\"")))
                .andExpect(content().string(not(containsString(typedPassword))));
    }

    /**
     * An employee submits the form anyway (e.g. by hand) → the 403 page.
     */
    @Test
    void createEmployee_employee_shows403Page() throws Exception {
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(userService).createEmployee(Role.EMPLOYEE, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), User.DEFAULT_WEEKLY_HOURS);

        // Act + Assert
        mockMvc.perform(post(UserController.CREATE_EMPLOYEE_PATH)
                        .sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", NEW_EMPLOYEE_NAME)
                        .param("email", NEW_EMPLOYEE_EMAIL)
                        .param("password", VALID_PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /*
     * Potential ideas for additional tests:
     * logout: POST /logout invalidates the session and redirects to /login
     * session: after a correct login, "userName" is stored in the session too
     * rendering: the error message is actually shown in the HTML (content().string(containsString(...)))
     */

    // =====================================================================
    // US14: competences on the Medarbejdere page
    // =====================================================================

    private static final Competence FRONTEND = new Competence(3, "Frontend");
    private static final Competence TEST = new Competence(5, "Test");

    /** Mads with Frontend, as a new object so tests don't change the shared EMPLOYEE_USER. */
    private User madsWithFrontend() {
        User mads = new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        mads.setCompetences(List.of(FRONTEND));
        return mads;
    }

    /**
     * The list → each employee's competences as tags; a manager gets a dash.
     */
    @Test
    void listEmployees_employeeWithCompetence_showsItAsTag() throws Exception {
        // Arrange
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(madsWithFrontend(), MANAGER_USER));

        // Act
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span class=\"competence\">Frontend</span>")));
    }

    /**
     * The create panel → a checkbox for every competence in the shared list.
     */
    @Test
    void listEmployees_newParam_showsCompetenceCheckboxes() throws Exception {
        // Arrange
        when(userService.getCompetenceList(Role.MANAGER)).thenReturn(List.of(FRONTEND, TEST));

        // Act
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("new", "true")
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(model().attribute(UserController.COMPETENCES, List.of(FRONTEND, TEST)))
                .andExpect(content().string(containsString("name=\"competenceIds\" value=\"3\"")))
                .andExpect(content().string(containsString("name=\"competenceIds\" value=\"5\"")));
    }

    /**
     * The edit panel → the employee's competences are ticked, the others aren't, inside the panel's one form,
     * so "Gem" will save them with the name and e-mail.
     */
    @Test
    void listEmployees_editParam_ticksTheEmployeesCompetences() throws Exception {
        // Arrange
        when(userService.getCompetenceList(Role.MANAGER)).thenReturn(List.of(FRONTEND, TEST));
        when(userService.getEmployee(Role.MANAGER, EMPLOYEE_ID)).thenReturn(madsWithFrontend());

        // Act
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("edit", String.valueOf(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"3\" checked=\"checked\"")))
                .andExpect(content().string(not(containsString("value=\"5\" checked=\"checked\""))))
                .andExpect(content().string(not(containsString("Gem kompetencer"))));
    }

    // =====================================================================
    // US18: editing an employee
    // =====================================================================

    /** The address the edit panel posts to, for one user. */
    private static String updatePath(int id) {
        return UserController.UPDATE_EMPLOYEE_PATH.replace("{id}", String.valueOf(id));
    }

    /**
     * A manager saves valid input → the service gets the role, the id from the URL, the typed fields
     * and the ticked competences; then redirect to the list with a confirmation (AC2).
     */
    @Test
    void updateEmployee_validInput_redirectsToListWithFlash() throws Exception {
        // Act + Assert
        mockMvc.perform(post(updatePath(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_EMPLOYEE_NAME)
                        .param("email", NEW_EMPLOYEE_EMAIL)
                        .param("competenceIds", String.valueOf(FRONTEND.getId())))
                .andExpect(redirectedUrl(UserController.LIST_EMPLOYEES_PATH))
                .andExpect(flash().attribute(UserController.FLASH, UserController.EMPLOYEE_UPDATED));
        verify(userService).updateEmployee(Role.MANAGER, EMPLOYEE_ID, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL,
                List.of(FRONTEND.getId()), User.DEFAULT_WEEKLY_HOURS);
    }

    /**
     * Invalid input → the list with the edit panel still open for that user, the error,
     * and what was typed, not the saved values (AC3, same behaviour as the create panel).
     */
    @Test
    void updateEmployee_invalidInput_showsEditPanelWithErrorAndTypedValues() throws Exception {
        // Arrange
        doThrow(new InvalidInputException("E-mailen er ikke gyldig."))
                .when(userService).updateEmployee(Role.MANAGER, EMPLOYEE_ID, NEW_EMPLOYEE_NAME, "mads@", List.of(), User.DEFAULT_WEEKLY_HOURS);
        when(userService.getEmployee(Role.MANAGER, EMPLOYEE_ID)).thenReturn(EMPLOYEE_USER);

        // Act + Assert
        mockMvc.perform(post(updatePath(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", NEW_EMPLOYEE_NAME)
                        .param("email", "mads@"))
                .andExpect(status().isOk())
                .andExpect(view().name(UserController.EMPLOYEE_LIST_VIEW))
                .andExpect(model().attribute(UserController.SELECTED, EMPLOYEE_USER))
                .andExpect(model().attribute(UserController.ERROR, "E-mailen er ikke gyldig."))
                .andExpect(model().attributeDoesNotExist(UserController.CREATING))
                .andExpect(content().string(containsString("E-mailen er ikke gyldig.")))
                .andExpect(content().string(containsString("value=\"" + NEW_EMPLOYEE_NAME + "\"")))
                .andExpect(content().string(containsString("value=\"mads@\"")))
                .andExpect(content().string(not(containsString("value=\"" + EMPLOYEE_EMAIL + "\""))));
    }

    /**
     * An employee posts the form anyway (e.g. by hand) → the 403 page (AC6).
     */
    @Test
    void updateEmployee_employee_shows403Page() throws Exception {
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(userService).updateEmployee(Role.EMPLOYEE, EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, List.of(), User.DEFAULT_WEEKLY_HOURS);

        // Act + Assert
        mockMvc.perform(post(updatePath(EMPLOYEE_ID))
                        .sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE)
                        .param("name", EMPLOYEE_NAME)
                        .param("email", EMPLOYEE_EMAIL))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * An id no user has → the 404 page (AC7).
     */
    @Test
    void updateEmployee_unknownUser_shows404Page() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Medarbejderen findes ikke."))
                .when(userService).updateEmployee(Role.MANAGER, UNKNOWN_USER_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, List.of(), User.DEFAULT_WEEKLY_HOURS);

        // Act + Assert
        mockMvc.perform(post(updatePath(UNKNOWN_USER_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER)
                        .param("name", EMPLOYEE_NAME)
                        .param("email", EMPLOYEE_EMAIL))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * The edit panel → "Gem" is enabled and posts to the update address (AC1).
     */
    @Test
    void listEmployees_editParam_saveButtonIsEnabled() throws Exception {
        // Arrange
        when(userService.getEmployee(Role.MANAGER, EMPLOYEE_ID)).thenReturn(EMPLOYEE_USER);

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("edit", String.valueOf(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"" + updatePath(EMPLOYEE_ID) + "\"")))
                .andExpect(content().string(not(containsString("Kommer med US7"))));
    }

    // =====================================================================
    // US19: deleting an employee
    // =====================================================================

    /** The address the delete dialog posts to, for one user. */
    private static String deletePath(int id) {
        return UserController.DELETE_EMPLOYEE_PATH.replace("{id}", String.valueOf(id));
    }

    /**
     * A manager confirms the dialog → the service gets the role, the manager's own id and the id
     * from the URL; then redirect to the list with a confirmation (AC2).
     */
    @Test
    void deleteEmployee_confirmed_redirectsToListWithFlash() throws Exception {
        // Act + Assert
        mockMvc.perform(post(deletePath(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(redirectedUrl(UserController.LIST_EMPLOYEES_PATH))
                .andExpect(flash().attribute(UserController.FLASH, UserController.EMPLOYEE_DELETED));
        verify(userService).deleteEmployee(Role.MANAGER, MANAGER_ID, EMPLOYEE_ID);
    }

    /**
     * The service refuses (here: deleting yourself by a hand-made POST) → back to the list
     * with the reason as an error, and no confirmation (AC5, AC6).
     */
    @Test
    void deleteEmployee_refused_redirectsToListWithError() throws Exception {
        // Arrange
        doThrow(new InvalidInputException("Du kan ikke slette dig selv."))
                .when(userService).deleteEmployee(Role.MANAGER, MANAGER_ID, MANAGER_ID);

        // Act + Assert
        mockMvc.perform(post(deletePath(MANAGER_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(redirectedUrl(UserController.LIST_EMPLOYEES_PATH))
                .andExpect(flash().attribute(UserController.ERROR, "Du kan ikke slette dig selv."))
                .andExpect(flash().attributeCount(1));
    }

    /**
     * After a refused delete, the list page shows the reason (the error flash) with no panel open.
     */
    @Test
    void listEmployees_errorFlash_isShownOnThePage() throws Exception {
        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .flashAttr(UserController.ERROR, "Projektledere kan ikke slettes.")
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Projektledere kan ikke slettes.")));
    }

    /**
     * An employee posts the delete anyway → the 403 page (AC7).
     */
    @Test
    void deleteEmployee_employee_shows403Page() throws Exception {
        // Arrange
        doThrow(new ForbiddenException("Du har ikke adgang til denne side."))
                .when(userService).deleteEmployee(Role.EMPLOYEE, EMPLOYEE_ID, MANAGER_ID);

        // Act + Assert
        mockMvc.perform(post(deletePath(MANAGER_ID))
                        .sessionAttr("userId", EMPLOYEE_ID)
                        .sessionAttr("userRole", Role.EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    /**
     * An id no user has → the 404 page (AC8).
     */
    @Test
    void deleteEmployee_unknownUser_shows404Page() throws Exception {
        // Arrange
        doThrow(new NotFoundException("Medarbejderen findes ikke."))
                .when(userService).deleteEmployee(Role.MANAGER, MANAGER_ID, UNKNOWN_USER_ID);

        // Act + Assert
        mockMvc.perform(post(deletePath(UNKNOWN_USER_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"));
    }

    /**
     * The delete dialog → the button is enabled and posts to the delete address (AC1).
     */
    @Test
    void listEmployees_deleteParam_dialogButtonIsEnabled() throws Exception {
        // Arrange
        when(userService.getEmployee(Role.MANAGER, EMPLOYEE_ID)).thenReturn(EMPLOYEE_USER);

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("delete", String.valueOf(EMPLOYEE_ID))
                        .sessionAttr("userId", MANAGER_ID)
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(content().string(containsString("action=\"" + deletePath(EMPLOYEE_ID) + "\"")))
                .andExpect(content().string(not(containsString("Kommer med US8"))));
    }

    /**
     * A manager's edit panel → no "Slet medarbejder" button; an employee's panel has one.
     */
    @Test
    void listEmployees_editParam_managerPanelHasNoDeleteButton() throws Exception {
        // Arrange
        when(userService.getEmployee(Role.MANAGER, MANAGER_ID)).thenReturn(MANAGER_USER);

        // Act + Assert
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH).param("edit", String.valueOf(MANAGER_ID))
                        .sessionAttr("userId", EMPLOYEE_ID)   // someone else, so it's the role that hides it
                        .sessionAttr("userRole", Role.MANAGER))
                .andExpect(status().isOk())
                // the panel's delete link would point to the dialog for this manager
                .andExpect(content().string(not(containsString("/employees?delete=" + MANAGER_ID + "\""))));
    }

    // =====================================================================
    // Medarbejdere page: active tasks, next deadline and status
    // =====================================================================

    /** A task (parentId null) or subtask with the given deadline and status. */
    private static Task task(int id, Integer parentId, String deadline, WorkStatus status) {
        return new Task(id, 1, parentId, "Opgave " + id, null, 4, LocalDate.parse(deadline), status);
    }

    /** A new Mads with the given tasks, so the shared EMPLOYEE_USER is never changed. */
    private static User madsWith(List<Task> tasks) {
        User mads = new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        mads.setAssignedTasks(tasks);
        return mads;
    }

    /**
     * Mads has a task, a subtask and a finished task → 2 active, the subtask's earlier deadline, and "Tildelt".
     * The finished task's even earlier deadline is not the next one.
     */
    @Test
    void listEmployees_employeeWithTasks_showsCountDeadlineAndTildelt() throws Exception {
        // Arrange
        User mads = madsWith(List.of(
                task(1, null, "2027-03-01", WorkStatus.DONE),
                task(101, 2, "2027-03-05", WorkStatus.NOT_STARTED),
                task(2, null, "2027-03-10", WorkStatus.IN_PROGRESS)));
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(mads, MANAGER_USER));

        // Act
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Aktive opgaver")))
                .andExpect(content().string(containsString("<span>2</span>")))
                .andExpect(content().string(containsString("<span>05.03.2027</span>")))
                .andExpect(content().string(containsString("<span class=\"pill\">Tildelt</span>")))
                .andExpect(content().string(not(containsString("pill--active"))));
    }

    /** Mads has no tasks → 0, a dash for the deadline, and "Ledig". */
    @Test
    void listEmployees_employeeWithoutTasks_showsZeroDashAndLedig() throws Exception {
        // Arrange
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(madsWith(List.of()), MANAGER_USER));

        // Act
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span>0</span>")))
                .andExpect(content().string(containsString("<span class=\"pill pill--active\">Ledig</span>")))
                .andExpect(content().string(not(containsString(">Tildelt<"))));
    }

    /**
     * Busy Mads, a free employee and the manager → the subtitle counts 1 free; the manager isn't counted.
     * No placeholder data is left on the page.
     */
    @Test
    void listEmployees_subtitle_countsOnlyFreeEmployees() throws Exception {
        // Arrange
        User busy = madsWith(List.of(task(1, null, "2027-03-10", WorkStatus.NOT_STARTED)));
        User free = new User(7, "Carla", "carla@example.com", Role.EMPLOYEE);
        when(userService.getEmployees(Role.MANAGER)).thenReturn(List.of(busy, free, MANAGER_USER));

        // Act
        mockMvc.perform(get(UserController.LIST_EMPLOYEES_PATH)
                        .sessionAttr("userId", MANAGER_ID).sessionAttr("userRole", Role.MANAGER))
                // Assert
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("3 brugere · 2 medarbejdere")))
                .andExpect(content().string(containsString("<span> · 1 ledig</span>")))
                .andExpect(content().string(not(containsString("PLACEHOLDER"))));
    }
}