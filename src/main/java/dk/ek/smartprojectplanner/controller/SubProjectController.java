package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.service.RoleCheck;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.SubProjectService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Handles the web requests for creating a subproject under a project.
 * The rules live in SubProjectService, so this class only connects the web to the service.
 */
@Controller
public class SubProjectController {

    static final String NEW_PATH = "/projects/{projectId}/subprojects/new";
    static final String CREATE_PATH = "/projects/{projectId}/subprojects";
    static final String UPDATE_PATH = "/subprojects/{id}/update";
    static final String DELETE_PATH = "/subprojects/{id}/delete";
    static final String FORM_VIEW = "subprojects/form";

    // Model and flash names the template reads
    static final String PROJECT = "project";
    static final String SUB_PROJECT = "subProject";
    static final String STATUSES = "statuses";
    static final String ERROR = "error";
    static final String FLASH = "flash";

    static final String CREATED = "Delprojektet er oprettet.";
    static final String UPDATED = "Delprojektet er opdateret.";
    static final String DELETED = "Delprojektet er slettet.";
    static final String INVALID_INPUT = "Datoen kunne ikke læses. Vælg den i kalenderen.";

    private final SubProjectService subProjectService;
    private final ProjectService projectService;

    /**
     * Creates the controller with the services it needs.
     *
     * @param subProjectService creates subprojects
     * @param projectService    finds the parent project
     */
    public SubProjectController(SubProjectService subProjectService,
                                ProjectService projectService) {
        this.subProjectService = subProjectService;
        this.projectService = projectService;
    }

    /**
     * Shows an empty form for a new subproject. Only managers see it (others get the 403 page),
     * and an unknown project gives the 404 page.
     *
     * @param projectId the parent project's id, from the URL
     * @param userId    the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole  the logged-in user's role from the session, or null if there is none
     * @param model     gets the project, an empty subproject and the status choices
     * @return the form template
     */
    @GetMapping(NEW_PATH)
    public String showCreateForm(@PathVariable int projectId,
                                 @SessionAttribute("userId") int userId,
                                 @SessionAttribute(name = "userRole", required = false) Role userRole,
                                 Model model) {
        RoleCheck.requireManager(userRole);                    // employees get the 403 page
        projectService.requireAccess(userId, userRole, projectId);   // F2: only a project this user has access to
        Project project = projectService.getProject(projectId);  // unknown id gives the 404 page

        SubProject subProject = new SubProject();
        subProject.setProjectId(projectId);
        subProject.setStatus(WorkStatus.NOT_STARTED);       // the default choice

        model.addAttribute(SUB_PROJECT, subProject);
        addFormData(model, project);
        return FORM_VIEW;
    }

    /**
     * Receives the form. If the input is valid, the subproject is saved and the user is
     * sent back to the project page with a confirmation. If not, the form is shown again
     * with the error message and what the user typed.
     *
     * @param projectId     the parent project's id, from the URL; never taken from the form
     * @param userId        the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole      the logged-in user's role from the session; only managers may create
     * @param form          the form fields, bound into a SubProject
     * @param bindingResult errors from turning the text into a SubProject, e.g. an unreadable date
     * @param model         gets the error message if something is wrong
     * @param redirect      carries the confirmation across the redirect
     * @return a redirect to the project page on success, otherwise the form template
     */
    @PostMapping(CREATE_PATH)
    public String create(@PathVariable int projectId,
                         @SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @ModelAttribute(SUB_PROJECT) SubProject form,
                         BindingResult bindingResult,
                         Model model,
                         RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);                    // first, so an employee never gets further
        projectService.requireAccess(userId, userRole, projectId);   // F2: only a project this user has access to
        Project project = projectService.getProject(projectId);
        form.setProjectId(projectId);                             // the URL decides the project, not the form

        if (bindingResult.hasErrors()) {
            model.addAttribute(ERROR, INVALID_INPUT);
            addFormData(model, project);
            return FORM_VIEW;
        }
        try {
            subProjectService.create(userRole, form);
            redirect.addFlashAttribute(FLASH, CREATED);
            return "redirect:/projects/" + projectId;
        } catch (InvalidInputException e) {
            model.addAttribute(ERROR, e.getMessage());
            addFormData(model, project);
            return FORM_VIEW;
        }
    }

    /**
     * Receives the edit panel for a subproject (US7). If the input is valid, the subproject is updated and the user
     * goes back to the project page with a confirmation. If not, the panel opens again with the error message.
     * An unknown id gives the 404 page.
     *
     * @param id            the subproject's id, from the URL; never taken from the form
     * @param userId        the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole      the logged-in user's role from the session; only managers may update
     * @param form          the panel's fields, bound into a SubProject
     * @param bindingResult errors from turning the text into a SubProject, e.g. an unreadable date
     * @param redirect      carries the confirmation or the error message across the redirect
     * @return a redirect to the project page, with the panel open again if something is wrong
     */
    @PostMapping(UPDATE_PATH)
    public String update(@PathVariable int id,
                         @SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @ModelAttribute(SUB_PROJECT) SubProject form,
                         BindingResult bindingResult,
                         RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);   // first, so an employee never gets further
        projectService.requireAccessToSubProject(userId, userRole, id);   // F2: only a project this user has access to
        String projectPage = "redirect:/projects/" + subProjectService.getSubProject(id).getProjectId();
        String panel = projectPage + "?editSubProject=" + id;
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute(ERROR, INVALID_INPUT);
            return panel;
        }
        try {
            subProjectService.update(userRole, id, form);
            redirect.addFlashAttribute(FLASH, UPDATED);
            return projectPage;
        } catch (InvalidInputException e) {
            redirect.addFlashAttribute(ERROR, e.getMessage());
            return panel;
        }
    }

    /**
     * Receives the confirmed delete dialog for a subproject (US8). The subproject and everything below it are deleted,
     * and the user goes back to the project page with a confirmation. A user who isn't a manager gets the 403 page,
     * and an unknown id the 404 page (GlobalExceptionHandler).
     *
     * @param id       the subproject's id, from the URL
     * @param userId   the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole the logged-in user's role from the session; only managers may delete
     * @param redirect carries the confirmation across the redirect
     * @return a redirect to the project page the subproject belonged to
     */
    @PostMapping(DELETE_PATH)
    public String delete(@PathVariable int id,
                         @SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);   // first, so an employee can't learn which ids exist
        projectService.requireAccessToSubProject(userId, userRole, id);   // F2: only a project this user has access to
        int projectId = subProjectService.getSubProject(id).getProjectId();   // before deleting; afterwards it's gone
        subProjectService.delete(userRole, id);
        redirect.addFlashAttribute(FLASH, DELETED);
        return "redirect:/projects/" + projectId;
    }

    /**
     * Adds what the form needs besides the subproject itself: the parent project
     * (for the heading and its period) and the three status choices.
     *
     * @param model   the model to fill
     * @param project the parent project
     */
    private void addFormData(Model model, Project project) {
        model.addAttribute(PROJECT, project);
        model.addAttribute(STATUSES, WorkStatus.values());
    }
}