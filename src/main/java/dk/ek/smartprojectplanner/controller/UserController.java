package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.InvalidLoginException;
import dk.ek.smartprojectplanner.model.view.EmployeeForm;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.service.RoleCheck;
import dk.ek.smartprojectplanner.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


/**
 * Handles logging in and out, and a manager creating, editing and deleting employees.
 * A successful login stores the user's id, name and role in the session.
 * The rules (who may create users, validation, hashing and saving) live in
 * UserService, so this class only connects the web to the service.
 */
@Controller
public class UserController {

    // ---------- Paths and views ----------
    static final String NEW_EMPLOYEE_PATH = "/employees/new";
    static final String CREATE_EMPLOYEE_PATH = "/employees";
    static final String LIST_EMPLOYEES_PATH = "/employees";
    static final String UPDATE_EMPLOYEE_PATH = "/employees/{id}/update";
    static final String DELETE_EMPLOYEE_PATH = "/employees/{id}/delete";
    // The list page with the create panel open. "new=true", not a bare "?new": a parameter
    // without a value arrives as null in MockMvc and "" in a browser, so it couldn't be read reliably
    static final String NEW_EMPLOYEE_PANEL = LIST_EMPLOYEES_PATH + "?new=true";
    static final String EMPLOYEE_LIST_VIEW = "employees/list";
    // -------------------------------------------------------------------------------

    // The name the layout reads to show a one-time confirmation message.
    // It must match "flash" in fragments/layout.html
    static final String FLASH = "flash";

    static final String EMPLOYEE_CREATED = "Medarbejderen er oprettet.";
    static final String EMPLOYEE_UPDATED = "Medarbejderen er opdateret.";
    static final String EMPLOYEE_DELETED = "Medarbejderen er slettet.";

    // Model attribute names the employee list template reads
    static final String EMPLOYEES = "employees";
    static final String COMPETENCES = "competences";   // the shared list, for the checkboxes (US14)
    static final String SELECTED = "selected";
    static final String TO_DELETE = "toDelete";
    static final String CREATING = "creating";
    static final String EMPLOYEE_FORM = "employeeForm";
    static final String ERROR = "error";

    private final UserService userService;


    /**
     * Creates the controller with the service it needs.
     *
     * @param userService the service that logs users in and creates employees
     */
    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** Shows the login form. */
    @GetMapping("/login")
    public String showLoginForm() {
        return "login";
    }

    /**
     * Shows the Medarbejdere page. Only managers see it; anyone else gets the 403 page.
     * <p>
     *     {@code ?new=true} also opens the panel in create mode, {@code ?edit=<id>} the edit panel
     *     for that user, and {@code ?delete=<id>} the delete dialog. An unknown id gives the 404 page. The columns that need
     *     US13 are still placeholders in the template (search for "PLACEHOLDER").
     * </p>
     *
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @param create   true when the URL has {@code ?new=true}; false when it is missing
     * @param edit     the id of the user to edit, or null for no panel
     * @param delete   the id of the user to delete, or null for no dialog
     * @param model    gets "employees", and "creating" + an empty "employeeForm", "selected" or "toDelete" when asked for
     * @return the employee list template
     */
    @GetMapping(LIST_EMPLOYEES_PATH)
    public String listEmployees(@SessionAttribute(name = "userRole", required = false) Role userRole,
                                @RequestParam(name = "new", defaultValue = "false") boolean create,
                                @RequestParam(required = false) Integer edit,
                                @RequestParam(required = false) Integer delete,
                                Model model) {
        addListModel(model, userRole);
        // "new" is read here and not in the template: in a Thymeleaf expression, new is a keyword
        if (create) {
            model.addAttribute(CREATING, true);
            model.addAttribute(EMPLOYEE_FORM, new EmployeeForm());
        }
        if (edit != null) {
            model.addAttribute(SELECTED, userService.getEmployee(userRole, edit));
        }
        if (delete != null) {
            model.addAttribute(TO_DELETE, userService.getEmployee(userRole, delete));
        }
        return EMPLOYEE_LIST_VIEW;
    }

    /**
     * The old address of the create form. Creating now happens in the side panel on the
     * list page, so this sends managers there with the panel open. Anyone else gets the 403 page.
     *
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @return a redirect to the list page with the create panel open
     */
    @GetMapping(NEW_EMPLOYEE_PATH)
    public String showEmployeeForm(@SessionAttribute(name = "userRole", required = false) Role userRole) {
        RoleCheck.requireManager(userRole);
        return "redirect:" + NEW_EMPLOYEE_PANEL;
    }


    /**
     * Receives the create panel. If the input is valid, the employee is saved and the manager
     * is sent back to the list with a confirmation, where the new person now shows.
     * If a rule is broken, the list is shown again with the panel still open, the error message
     * and what was typed, except the password. If the user isn't a manager, the service throws
     * ForbiddenException, which becomes the 403 page.
     *
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @param form     the typed name, e-mail and password; @ModelAttribute also puts it in the model
     * @param model    used to send the list, the error message and the typed values to the template
     * @param redirect used to carry the confirmation message across the redirect
     * @return a redirect to the list on success, otherwise the list template with the panel open
     */
    @PostMapping(CREATE_EMPLOYEE_PATH)
    public String createEmployee(@SessionAttribute(name = "userRole", required = false) Role userRole,
                                 @ModelAttribute(EMPLOYEE_FORM) EmployeeForm form,
                                 Model model,
                                 RedirectAttributes redirect) {
        try {
            userService.createEmployee(userRole, form.getName(), form.getEmail(), form.getPassword(),
                    form.getCompetenceIds(), form.getWeeklyHours());

            redirect.addFlashAttribute(FLASH, EMPLOYEE_CREATED);
            return "redirect:" + LIST_EMPLOYEES_PATH;
        } catch (InvalidInputException ex) {
            // Rendered directly, not redirected, so the typed values survive (the playbook's rule).
            // The password is never sent back to the browser
            form.setPassword(null);
            addListModel(model, userRole);
            model.addAttribute(CREATING, true);
            model.addAttribute(ERROR, ex.getMessage());
            return EMPLOYEE_LIST_VIEW;
        }
    }

    /**
     * Receives the edit panel (US18). If the input is valid, the name, e-mail and competences
     * are saved and the manager is sent back to the list with a confirmation. If a rule is broken,
     * the list is shown again with the edit panel open, the error message and what was typed,
     * just like the create panel. Anyone but a manager gets the 403 page, an unknown id the 404 page.
     *
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @param id       the user to edit, from the URL
     * @param form     the typed name, e-mail and ticked competences; @ModelAttribute also puts it in the model
     * @param model    used to send the list, the user, the error message and the typed values to the template
     * @param redirect used to carry the confirmation message across the redirect
     * @return a redirect to the list on success, otherwise the list template with the edit panel open
     */
    @PostMapping(UPDATE_EMPLOYEE_PATH)
    public String updateEmployee(@SessionAttribute(name = "userRole", required = false) Role userRole,
                                 @PathVariable int id,
                                 @ModelAttribute(EMPLOYEE_FORM) EmployeeForm form,
                                 Model model,
                                 RedirectAttributes redirect) {
        try {
            userService.updateEmployee(userRole, id, form.getName(), form.getEmail(), form.getCompetenceIds(),
                    form.getWeeklyHours());

            redirect.addFlashAttribute(FLASH, EMPLOYEE_UPDATED);
            return "redirect:" + LIST_EMPLOYEES_PATH;
        } catch (InvalidInputException ex) {
            // Rendered directly, not redirected, so the typed values survive (same as the create panel)
            addListModel(model, userRole);
            model.addAttribute(SELECTED, userService.getEmployee(userRole, id));
            model.addAttribute(ERROR, ex.getMessage());
            return EMPLOYEE_LIST_VIEW;
        }
    }

    /**
     * Receives the delete dialog (US19). The employee is deleted and the manager is sent back
     * to the list with a confirmation. If the service refuses (yourself, or a project manager),
     * the list is shown with the reason instead. Anyone but a manager gets the 403 page,
     * an unknown id the 404 page.
     *
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @param userId   the logged-in user's id from the session, so the service can refuse deleting yourself
     * @param id       the user to delete, from the URL
     * @param redirect used to carry the confirmation or the error across the redirect
     * @return a redirect to the list
     */
    @PostMapping(DELETE_EMPLOYEE_PATH)
    public String deleteEmployee(@SessionAttribute(name = "userRole", required = false) Role userRole,
                                 @SessionAttribute(name = "userId", required = false) Integer userId,
                                 @PathVariable int id,
                                 RedirectAttributes redirect) {
        try {
            userService.deleteEmployee(userRole, userId, id);
            redirect.addFlashAttribute(FLASH, EMPLOYEE_DELETED);
        } catch (InvalidInputException ex) {
            // Nothing was typed, so there is nothing to keep: a redirect with the reason is enough
            redirect.addFlashAttribute(ERROR, ex.getMessage());
        }
        return "redirect:" + LIST_EMPLOYEES_PATH;
    }

    /**
     * Puts what the list page always needs in the model. Used both when the page is shown
     * and when the create panel is shown again after invalid input.
     *
     * @param model    the model to fill
     * @param userRole the logged-in user's role; the service refuses anyone but a manager
     */
    private void addListModel(Model model, Role userRole) {
        model.addAttribute(EMPLOYEES, userService.getEmployees(userRole));
        model.addAttribute(COMPETENCES, userService.getCompetenceList(userRole));
    }



    /**
     * Logs the user in and sends them to their front page.
     *
     * @param email    the e-mail the user typed
     * @param password the password the user typed, in plain text
     * @param request  the request; its session gets a new id at login (F6)
     * @param session  the session where the logged-in user's id, name and role are stored
     * @param model    gets an {@code "error"} message if the login fails
     * @return a redirect to {@code /} on success, otherwise the login page with an error
     */
    @PostMapping("/login")
    public String login(@RequestParam String email,
                        @RequestParam String password,
                        HttpServletRequest request,
                        HttpSession session,
                        Model model) {
        try {
            User user = userService.login(email, password);
            // F6: a new session id at login, so an id someone planted before login is useless (session fixation)
            request.changeSessionId();
            session.setAttribute("userId", user.getId());
            session.setAttribute("userName", user.getName());   // shown in the header
            session.setAttribute("userRole", user.getRole());   // used for "only managers" checks
            return "redirect:/";
        } catch (InvalidLoginException e) {
            model.addAttribute("error", e.getMessage());
            return "login";
        }
    }

    /**
     * Logs the user out by ending the session.
     *
     * @param session the current session, which is invalidated
     * @return a redirect to {@code /login}
     */
    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }
}