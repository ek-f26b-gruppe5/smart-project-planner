package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.RoleCheck;
import dk.ek.smartprojectplanner.service.TaskService;
import dk.ek.smartprojectplanner.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;

/**
 * Handles the web requests for creating a task in a subproject and a subtask under a task,
 * and for assigning employees to a task or subtask.
 * The rules live in TaskService, so this class only connects the web to the service.
 */
@Controller
public class TaskController {

    static final String NEW_PATH = "/subprojects/{subProjectId}/tasks/new";
    static final String CREATE_PATH = "/subprojects/{subProjectId}/tasks";
    static final String FORM_VIEW = "tasks/form";

    static final String NEW_SUBTASK_PATH = "/tasks/{taskId}/subtasks/new";
    static final String CREATE_SUBTASK_PATH = "/tasks/{taskId}/subtasks";
    static final String SUBTASK_FORM_VIEW = "tasks/subtask-form";

    static final String ASSIGN_PATH = "/tasks/{taskId}/assignees";   // GET shows the form, POST saves it
    static final String ASSIGN_VIEW = "tasks/assign-form";

    static final String UPDATE_PATH = "/tasks/{taskId}/update";   // tasks and subtasks alike
    static final String DELETE_PATH = "/tasks/{taskId}/delete";   // tasks and subtasks alike

    // Model and flash names the template reads. "error" and "flash" match the other forms
    static final String TASK = "task";
    static final String SUB_PROJECT = "subProject";
    static final String PARENT_TASK = "parentTask";
    static final String PROJECT_ID = "projectId";
    static final String EMPLOYEES = "employees";
    static final String ASSIGNED_IDS = "assignedIds";   // the ids whose boxes are ticked
    static final String COMPETENCES = "competences";   // US15: the list for the select and the chips
    static final String LACKING_IDS = "lackingIds";     // US15: employees who lack the task's competence
    static final String ERROR = "error";
    static final String FLASH = "flash";

    static final String CREATED = "Opgaven er oprettet.";
    static final String SUBTASK_CREATED = "Delopgaven er oprettet.";
    static final String ASSIGNED = "Medarbejdere er tildelt.";
    static final String UPDATED = "Opgaven er opdateret.";
    static final String DELETED = "Opgaven er slettet.";
    static final String UNREADABLE_INPUT = "Timer eller deadline kunne ikke læses. Skriv et helt tal og vælg datoen i kalenderen.";

    private final TaskService taskService;
    private final UserService userService;
    private final ProjectService projectService;

    /**
     * Creates the controller with the services it needs.
     *
     * @param taskService    the service that creates tasks
     * @param userService    owns the competence list (US15), reused here
     * @param projectService decides which projects the user has access to (F2)
     */
    public TaskController(TaskService taskService, UserService userService, ProjectService projectService) {
        this.taskService = taskService;
        this.userService = userService;
        this.projectService = projectService;
    }

    /**
     * Shows an empty form for a new task in the subproject. Only managers see it;
     * anyone else gets the 403 page, and an unknown subproject gives the 404 page.
     *
     * @param subProjectId the subproject from the URL
     * @param userId       the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole     the logged-in user's role from the session, or null if there is none
     * @param model        gets an empty task to bind to and the subproject to show
     * @return the form template
     */
    @GetMapping(NEW_PATH)
    public String showCreateForm(@PathVariable int subProjectId,
                                 @SessionAttribute("userId") int userId,
                                 @SessionAttribute(name = "userRole", required = false) Role userRole,
                                 Model model) {
        RoleCheck.requireManager(userRole);
        projectService.requireAccessToSubProject(userId, userRole, subProjectId);   // F2: only a project this user has access to
        model.addAttribute(SUB_PROJECT, taskService.getSubProject(subProjectId));
        model.addAttribute(COMPETENCES, userService.getCompetenceList(userRole));
        model.addAttribute(TASK, new Task());
        return FORM_VIEW;
    }

    /**
     * Receives the form. If the input is valid, the task is saved and the user gets an empty
     * form again with a confirmation, so the next task can be added right away. If not, the
     * form is shown again with the error message and what the user typed.
     *
     * @param subProjectId  the subproject from the URL; never taken from the form
     * @param userId        the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole      the logged-in user's role from the session; only managers may create
     * @param form          the form fields, bound into a Task
     * @param bindingResult errors from turning the text into a Task, e.g. hours that aren't a number
     * @param model         gets the error message and the subproject if something is wrong
     * @param redirect      carries the confirmation across the redirect
     * @return a redirect to an empty form on success, otherwise the form template
     */
    @PostMapping(CREATE_PATH)
    public String create(@PathVariable int subProjectId,
                         @SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @ModelAttribute(TASK) Task form,
                         BindingResult bindingResult,
                         Model model,
                         RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);   // first, so an employee never even gets an input message
        projectService.requireAccessToSubProject(userId, userRole, subProjectId);   // F2: only a project this user has access to
        if (bindingResult.hasErrors()) {
            return showFormAgain(subProjectId, userRole, UNREADABLE_INPUT, model);
        }
        try {
            taskService.create(userRole, subProjectId, form);
            redirect.addFlashAttribute(FLASH, CREATED);
            return "redirect:/projects/" + taskService.getSubProject(subProjectId).getProjectId();
        } catch (InvalidInputException e) {
            return showFormAgain(subProjectId, userRole, e.getMessage(), model);
        }

    }

    /** Shows the form again with a message; the typed values are already in the model as "task". */
    private String showFormAgain(int subProjectId, Role userRole, String message, Model model) {
        model.addAttribute(ERROR, message);
        model.addAttribute(SUB_PROJECT, taskService.getSubProject(subProjectId));
        model.addAttribute(COMPETENCES, userService.getCompetenceList(userRole));
        return FORM_VIEW;
    }

    /**
     * Shows an empty form for a new subtask under the task. Only managers see it;
     * anyone else gets the 403 page, and an unknown task or a subtask gives the 404 page.
     *
     * @param taskId   the parent task from the URL
     * @param userId   the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @param model    gets an empty task to bind to, the parent task and the project id for the back link
     * @return the subtask form template
     */
    @GetMapping(NEW_SUBTASK_PATH)
    public String showCreateSubtaskForm(@PathVariable int taskId,
                                        @SessionAttribute("userId") int userId,
                                        @SessionAttribute(name = "userRole", required = false) Role userRole,
                                        Model model) {
        RoleCheck.requireManager(userRole);
        projectService.requireAccess(userId, userRole, taskService.getProjectIdForTask(taskId));   // F2: only a project this user has access to
        addSubtaskFormData(taskId, userRole, model);
        model.addAttribute(TASK, new Task());
        return SUBTASK_FORM_VIEW;
    }

    /**
     * Receives the subtask form. If the input is valid, the subtask is saved and the user goes back
     * to the project page with a confirmation. If not, the form is shown again with the error message
     * and what the user typed.
     *
     * @param taskId        the parent task from the URL; never taken from the form
     * @param userId        the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole      the logged-in user's role from the session; only managers may create
     * @param form          the form fields, bound into a Task
     * @param bindingResult errors from turning the text into a Task, e.g. hours that aren't a number
     * @param model         gets the error message and the parent task if something is wrong
     * @param redirect      carries the confirmation across the redirect
     * @return a redirect to the project page on success, otherwise the subtask form template
     */
    @PostMapping(CREATE_SUBTASK_PATH)
    public String createSubtask(@PathVariable int taskId,
                                @SessionAttribute("userId") int userId,
                                @SessionAttribute(name = "userRole", required = false) Role userRole,
                                @ModelAttribute(TASK) Task form,
                                BindingResult bindingResult,
                                Model model,
                                RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);   // first, so an employee never even gets an input message
        projectService.requireAccess(userId, userRole, taskService.getProjectIdForTask(taskId));   // F2: only a project this user has access to
        if (bindingResult.hasErrors()) {
            return showSubtaskFormAgain(taskId, userRole, UNREADABLE_INPUT, model);
        }
        try {
            taskService.createSubtask(userRole, taskId, form);
            redirect.addFlashAttribute(FLASH, SUBTASK_CREATED);
            return "redirect:/projects/" + taskService.getProjectIdForTask(taskId);
        } catch (InvalidInputException e) {
            return showSubtaskFormAgain(taskId, userRole, e.getMessage(), model);
        }
    }

    /** Shows the subtask form again with a message; the typed values are already in the model as "task". */
    private String showSubtaskFormAgain(int taskId, Role userRole, String message, Model model) {
        model.addAttribute(ERROR, message);
        addSubtaskFormData(taskId, userRole, model);
        return SUBTASK_FORM_VIEW;
    }

    /** Puts the parent task, its project id (heading and back link) and the competence list (US15) in the model. */
    private void addSubtaskFormData(int taskId, Role userRole, Model model) {
        Task parent = taskService.getTask(taskId);
        taskService.requireCanHaveSubtasks(parent);   // a subtask can't get subtasks, so no form for it
        model.addAttribute(PARENT_TASK, parent);
        model.addAttribute(PROJECT_ID, taskService.getProjectIdForTask(taskId));
        model.addAttribute(COMPETENCES, userService.getCompetenceList(userRole));
    }

    // ---------- US13: assign employees to a task or subtask ----------

    /**
     * Shows the employees as checkboxes, with the ones already assigned ticked. Only managers see it;
     * anyone else gets the 403 page, and an unknown task gives the 404 page.
     *
     * @param taskId   the task or subtask from the URL
     * @param userId   the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @param model    gets the task, the project id for the back link, the employees and the ticked ids
     * @return the assignment form template
     */
    @GetMapping(ASSIGN_PATH)
    public String showAssignForm(@PathVariable int taskId,
                                 @SessionAttribute("userId") int userId,
                                 @SessionAttribute(name = "userRole", required = false) Role userRole,
                                 Model model) {
        RoleCheck.requireManager(userRole);
        projectService.requireAccess(userId, userRole, taskService.getProjectIdForTask(taskId));   // F2: only a project this user has access to
        List<Integer> assignedIds = new ArrayList<>();
        for (User assignee : taskService.getAssignees(taskId)) {
            assignedIds.add(assignee.getId());
        }
        addAssignFormData(taskId, userRole, assignedIds, model);
        return ASSIGN_VIEW;
    }

    /**
     * Receives the ticked employees. If they are valid, they replace the task's assignees and the user
     * goes back to the project page with a confirmation. If not, the form is shown again with the
     * error message and the boxes the user ticked.
     *
     * @param taskId   the task or subtask from the URL; never taken from the form
     * @param userId   the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole the logged-in user's role from the session; only managers may assign
     * @param userIds  the ticked employees' ids; null if no box is ticked, which removes everyone
     * @param model    gets the error message and the form data if something is wrong
     * @param redirect carries the confirmation across the redirect
     * @return a redirect to the project page on success, otherwise the assignment form template
     */
    @PostMapping(ASSIGN_PATH)
    public String assign(@PathVariable int taskId,
                         @SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @RequestParam(name = "userIds", required = false) List<Integer> userIds,
                         Model model,
                         RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);   // first, so an employee never even gets an input message
        projectService.requireAccess(userId, userRole, taskService.getProjectIdForTask(taskId));   // F2: only a project this user has access to
        try {
            taskService.assignEmployees(userRole, taskId, userIds);
            redirect.addFlashAttribute(FLASH, ASSIGNED);
            return "redirect:/projects/" + taskService.getProjectIdForTask(taskId);
        } catch (InvalidInputException e) {
            model.addAttribute(ERROR, e.getMessage());
            addAssignFormData(taskId, userRole, userIds == null ? List.of() : userIds, model);
            return ASSIGN_VIEW;
        }
    }

    /**
     * Puts what the assignment form shows in the model: the task, the back link, the employees and the ticks,
     * and for US15 the competence list and who lacks the task's competence. Lacking it only warns; it never blocks.
     */
    private void addAssignFormData(int taskId, Role userRole, List<Integer> assignedIds, Model model) {
        Task task = taskService.getTask(taskId);
        List<User> employees = taskService.getAssignableEmployees(userRole);
        model.addAttribute(TASK, task);
        model.addAttribute(PROJECT_ID, taskService.getProjectIdForTask(taskId));
        model.addAttribute(EMPLOYEES, employees);
        model.addAttribute(ASSIGNED_IDS, assignedIds);
        model.addAttribute(COMPETENCES, userService.getCompetenceList(userRole));
        model.addAttribute(LACKING_IDS, taskService.findLackingCompetence(task, employees));
    }

    /**
     * Receives the edit panel for a task or subtask (US7). If the input is valid, it is updated and the user
     * goes back to the project page with a confirmation. If not, the panel opens again with the error message.
     * A task with subtasks sends no hours; the service then keeps its stored hours. An unknown id gives the 404 page.
     *
     * @param taskId        the task's id, from the URL; never taken from the form
     * @param userId        the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole      the logged-in user's role from the session; only managers may update
     * @param form          the panel's fields, bound into a Task
     * @param bindingResult errors from turning the text into a Task, e.g. hours that aren't a number
     * @param redirect      carries the confirmation or the error message across the redirect
     * @return a redirect to the project page, with the panel open again if something is wrong
     */
    @PostMapping(UPDATE_PATH)
    public String update(@PathVariable int taskId,
                         @SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @ModelAttribute(TASK) Task form,
                         BindingResult bindingResult,
                         RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);   // first, so an employee never gets further
        projectService.requireAccess(userId, userRole, taskService.getProjectIdForTask(taskId));   // F2: only a project this user has access to
        String projectPage = "redirect:/projects/" + taskService.getProjectIdForTask(taskId);
        String panel = projectPage + "?editTask=" + taskId;
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute(ERROR, UNREADABLE_INPUT);
            return panel;
        }
        try {
            taskService.update(userRole, taskId, form);
            redirect.addFlashAttribute(FLASH, UPDATED);
            return projectPage;
        } catch (InvalidInputException e) {
            redirect.addFlashAttribute(ERROR, e.getMessage());
            return panel;
        }
    }

    /**
     * Receives the confirmed delete dialog for a task or subtask (US8). It is deleted with its subtasks and
     * assignments, and the user goes back to the project page with a confirmation. A user who isn't a manager
     * gets the 403 page, and an unknown id the 404 page (GlobalExceptionHandler).
     *
     * @param taskId   the task's id, from the URL
     * @param userId   the logged-in user's id, from the session; only their own projects (F2)
     * @param userRole the logged-in user's role from the session; only managers may delete
     * @param redirect carries the confirmation across the redirect
     * @return a redirect to the project page the task belonged to
     */
    @PostMapping(DELETE_PATH)
    public String delete(@PathVariable int taskId,
                         @SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         RedirectAttributes redirect) {
        RoleCheck.requireManager(userRole);   // first, so an employee can't learn which ids exist
        projectService.requireAccess(userId, userRole, taskService.getProjectIdForTask(taskId));   // F2: only a project this user has access to
        int projectId = taskService.getProjectIdForTask(taskId);   // before deleting; afterwards it's gone
        taskService.delete(userRole, taskId);
        redirect.addFlashAttribute(FLASH, DELETED);
        return "redirect:/projects/" + projectId;
    }
}