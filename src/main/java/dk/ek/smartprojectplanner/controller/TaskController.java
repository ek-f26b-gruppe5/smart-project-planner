package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.service.TaskService;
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
 * Handles the web requests for creating a task in a subproject.
 * The rules live in TaskService, so this class only connects the web to the service.
 */
@Controller
public class TaskController {

    static final String NEW_PATH = "/sub-projects/{subProjectId}/tasks/new";
    static final String CREATE_PATH = "/sub-projects/{subProjectId}/tasks";
    static final String FORM_VIEW = "tasks/form";

    // Model and flash names the template reads. "error" and "flash" match the other forms
    static final String TASK = "task";
    static final String SUB_PROJECT = "subProject";
    static final String ERROR = "error";
    static final String FLASH = "flash";

    static final String CREATED = "Opgaven er oprettet.";
    static final String UNREADABLE_INPUT = "Timer eller deadline kunne ikke læses. Skriv et helt tal og vælg datoen i kalenderen.";

    private final TaskService taskService;

    /**
     * Creates the controller with the service it needs.
     *
     * @param taskService the service that creates tasks
     */
    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    /**
     * Shows an empty form for a new task in the subproject. Only managers see it;
     * anyone else gets the 403 page, and an unknown subproject gives the 404 page.
     *
     * @param subProjectId the subproject from the URL
     * @param userRole     the logged-in user's role from the session, or null if there is none
     * @param model        gets an empty task to bind to and the subproject to show
     * @return the form template
     */
    @GetMapping(NEW_PATH)
    public String showCreateForm(@PathVariable int subProjectId,
                                 @SessionAttribute(name = "userRole", required = false) Role userRole,
                                 Model model) {
        taskService.requireCanCreate(userRole);
        model.addAttribute(SUB_PROJECT, taskService.getSubProject(subProjectId));
        model.addAttribute(TASK, new Task());
        return FORM_VIEW;
    }

    /**
     * Receives the form. If the input is valid, the task is saved and the user gets an empty
     * form again with a confirmation, so the next task can be added right away. If not, the
     * form is shown again with the error message and what the user typed.
     *
     * @param subProjectId  the subproject from the URL; never taken from the form
     * @param userRole      the logged-in user's role from the session; only managers may create
     * @param form          the form fields, bound into a Task
     * @param bindingResult errors from turning the text into a Task, e.g. hours that aren't a number
     * @param model         gets the error message and the subproject if something is wrong
     * @param redirect      carries the confirmation across the redirect
     * @return a redirect to an empty form on success, otherwise the form template
     */
    @PostMapping(CREATE_PATH)
    public String create(@PathVariable int subProjectId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @ModelAttribute(TASK) Task form,
                         BindingResult bindingResult,
                         Model model,
                         RedirectAttributes redirect) {
        taskService.requireCanCreate(userRole);   // first, so an employee never even gets an input message
        if (bindingResult.hasErrors()) {
            return showFormAgain(subProjectId, UNREADABLE_INPUT, model);
        }
        try {
            taskService.create(userRole, subProjectId, form);
            redirect.addFlashAttribute(FLASH, CREATED);
            return "redirect:/sub-projects/" + subProjectId + "/tasks/new";
        } catch (InvalidInputException e) {
            return showFormAgain(subProjectId, e.getMessage(), model);
        }
    }

    /** Shows the form again with a message; the typed values are already in the model as "task". */
    private String showFormAgain(int subProjectId, String message, Model model) {
        model.addAttribute(ERROR, message);
        model.addAttribute(SUB_PROJECT, taskService.getSubProject(subProjectId));
        return FORM_VIEW;
    }
}
